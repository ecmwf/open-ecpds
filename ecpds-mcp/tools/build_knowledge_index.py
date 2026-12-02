#!/usr/bin/env python3
"""Build a small, offline, commit-addressed knowledge artifact."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys


ALLOWED_PATHS = frozenset({
    "docs/configuration/master.md",
    "docs/configuration/monitor.md",
    "docs/configuration/mover.md",
    "src/main/java/ecmwf/common/version/Version.java",
    "src/main/java/ecmwf/ecpds/master/transfer/DestinationOption.java",
    "src/main/java/ecmwf/ecpds/master/transfer/StatusFactory.java",
    "src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java",
})
MAX_FILE_BYTES = 262144
MAX_LINE_BYTES = 2048
MAX_CHUNK_BYTES = 8192
MAX_CHUNK_LINES = 32
MAX_CHUNKS = 32768
MAX_ARTIFACT_BYTES = 8 * 1024 * 1024


class IndexError_(Exception):
    pass


def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def digest(value):
    return hashlib.sha256(value).hexdigest()


def git(root, *args):
    # Do not let a caller's Git environment or replacement objects redirect the
    # revision or blob lookup. No shell, network, hooks, checkout or fetch.
    env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
    env.update(GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull,
               GIT_NO_REPLACE_OBJECTS="1", GIT_TERMINAL_PROMPT="0")
    try:
        result = subprocess.run(
            ["git", "--no-optional-locks", "-c", "core.fsmonitor=false", "-C", str(root), *args],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=env, timeout=30, check=True,
        )
    except (OSError, subprocess.SubprocessError) as exc:
        raise IndexError_("Git source verification failed") from exc
    return result.stdout


def verify_source(root, revision):
    if not re.fullmatch(r"[0-9a-f]{40}", revision):
        raise IndexError_("revision must be a full lowercase 40-hex commit")
    try:
        top = Path(os.fsdecode(git(root, "rev-parse", "--show-toplevel")).strip()).resolve()
        head = git(root, "rev-parse", "--verify", "HEAD^{commit}").decode("ascii").strip()
        object_format = git(root, "rev-parse", "--show-object-format").decode("ascii").strip()
    except (UnicodeError, ValueError) as exc:
        raise IndexError_("invalid Git provenance") from exc
    if top != root or object_format != "sha1" or head != revision:
        raise IndexError_("source root or HEAD does not match the requested SHA-1 revision")
    if any(not line.startswith(b"H ") for line in git(root, "ls-files", "-v", "-z").split(b"\0") if line):
        raise IndexError_("source has hidden or unresolved index entries")
    if git(root, "status", "--porcelain=v1", "--untracked-files=normal", "--ignore-submodules=none"):
        raise IndexError_("source worktree or index is dirty")


def source_file(root, revision, path):
    tree = git(root, "ls-tree", revision, "--", path)
    match = re.fullmatch(rb"100(644|755) blob ([0-9a-f]{40})\t" + re.escape(path.encode()) + rb"\n", tree)
    if not match:
        raise IndexError_("allowlisted input is missing or is not a regular Git blob: " + path)
    obj = revision + ":" + path
    try:
        size = int(git(root, "cat-file", "-s", obj))
    except ValueError as exc:
        raise IndexError_("invalid Git blob size") from exc
    if size > MAX_FILE_BYTES:
        raise IndexError_("allowlisted input exceeds the file limit: " + path)
    data = git(root, "cat-file", "blob", obj)
    blob_id = hashlib.sha1(b"blob " + str(size).encode("ascii") + b"\0" + data).hexdigest()
    if len(data) != size or blob_id.encode("ascii") != match.group(2):
        raise IndexError_("Git blob does not match its object ID")
    try:
        text = data.decode("utf-8")
    except UnicodeError as exc:
        raise IndexError_("allowlisted input is not UTF-8: " + path) from exc
    if "\x00" in text or "\r" in text:
        raise IndexError_("input must be LF text without NUL: " + path)
    return data, text


def chunks(path, text):
    result = []
    current = []
    size = 0
    start = 1
    lines = text.split("\n")
    if lines[-1] == "":
        lines.pop()
    for line_number, part in enumerate(lines, 1):
        line = part + ("\n" if line_number < len(lines) or text.endswith("\n") else "")
        line_size = len(line.encode("utf-8"))
        if line_size > MAX_LINE_BYTES:
            raise IndexError_("line exceeds the limit: " + path)
        if current and (len(current) == MAX_CHUNK_LINES or size + line_size > MAX_CHUNK_BYTES):
            result.append({"path": path, "startLine": start, "endLine": line_number - 1, "text": "".join(current)})
            current, size, start = [], 0, line_number
        current.append(line)
        size += line_size
    if current:
        result.append({"path": path, "startLine": start, "endLine": start + len(current) - 1,
                       "text": "".join(current)})
    return result


def build(root, revision, includes):
    root = Path(root).resolve(strict=True)
    if not includes or len(includes) != len(set(includes)) or not set(includes) <= ALLOWED_PATHS:
        raise IndexError_("select one or more distinct, explicitly allowlisted inputs")
    verify_source(root, revision)
    files, entries = [], []
    for path in sorted(includes):
        data, text = source_file(root, revision, path)
        files.append({"path": path, "sizeBytes": len(data), "sha256": digest(data)})
        entries.extend(chunks(path, text))
        if len(entries) > MAX_CHUNKS:
            raise IndexError_("index exceeds the chunk limit")
    verify_source(root, revision)
    payload = {"schemaVersion": 1, "sourceRevision": revision, "files": files, "chunks": entries}
    result = {"payload": payload, "payloadSha256": digest(canonical(payload))}
    if len(canonical(result)) + 1 > MAX_ARTIFACT_BYTES:
        raise IndexError_("index exceeds the artifact limit")
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True, help="clean Git worktree root")
    parser.add_argument("--revision", required=True, help="full lowercase 40-hex HEAD commit")
    parser.add_argument("--include", action="append", required=True, choices=sorted(ALLOWED_PATHS))
    parser.add_argument("--output", required=True, help="new output file outside the source worktree")
    args = parser.parse_args(argv)
    try:
        root = Path(args.source).resolve(strict=True)
        requested = Path(args.output).absolute()
        output = requested.parent.resolve(strict=True) / requested.name
        if output == root or root in output.parents:
            raise IndexError_("output must be outside the source worktree")
        artifact = build(root, args.revision, args.include)
        # Exclusive creation avoids replacing an existing artifact or following a symlink.
        stream = open(output, "xb")
        try:
            with stream:
                stream.write(canonical(artifact) + b"\n")
        except OSError:
            output.unlink()
            raise
    except (IndexError_, OSError) as exc:
        print("knowledge index: " + str(exc), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
