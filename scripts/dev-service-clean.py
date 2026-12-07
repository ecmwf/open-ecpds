#!/usr/bin/env python3
"""Reset development service data, including the selected Compose project's volumes."""

import argparse
import os
from pathlib import Path
import re
import runpy
import shlex
import subprocess
import sys

import yaml


def clean(args):
    engine = shlex.split(args.engine)
    compose = shlex.split(args.compose)
    command = compose + ["-f", args.file, "--profile", "fdb",
                         "--profile", "openbao", "--profile", "otel"]
    config = yaml.safe_load(subprocess.check_output(command + ["config"], text=True))
    names = [volume_name(config, compose, args.file, logical)
             for logical in (args.volume or config["volumes"])]
    runtime = None
    if not args.volume:
        # Reuse the guarded, placeholder-preserving reset without running credential setup.
        runtime = runpy.run_path(str(Path(__file__).with_name("dev-secrets.py")))
        paths = runtime["runtime_cleanup_paths"]()

    containers = subprocess.check_output(command + ["ps", "-a", "-q"] + args.service, text=True)
    if containers.strip():
        subprocess.run(command + ["stop", "--timeout", "60"] + args.service, check=True)
        subprocess.run(command + ["rm", "--force"] + args.service, check=True)
    volumes = subprocess.check_output(engine + ["volume", "ls", "--format", "{{.Name}}"], text=True)
    for name in dict.fromkeys(names):
        if name in volumes.splitlines():
            subprocess.run(engine + ["volume", "rm", "--", name], check=True)
            print("Removed development service volume:", name)
        else:
            print("No development service volume to remove:", name)
    if runtime is not None:
        runtime["cleanup_runtime_data"](paths)


def volume_name(config, compose, filename, logical):
    volume = config["volumes"][logical]
    if volume is None:
        volume = {}
    if not isinstance(volume, dict):
        raise ValueError("Invalid development service volume configuration.")
    if volume.get("external") not in (None, False):
        raise ValueError("Refusing to delete an external development service volume.")

    name = volume.get("name")
    if name is None:
        # Podman Compose leaves volume names unexpanded in its rendered YAML.
        parser = argparse.ArgumentParser(add_help=False)
        parser.add_argument("-p", "--project-name")
        parser.add_argument("--project-directory")
        parser.add_argument("-f", "--file", action="append")
        options, _ = parser.parse_known_args(compose[1:])
        directory = Path((options.file or [filename])[0]).resolve().parent
        project = (options.project_name or os.environ.get("COMPOSE_PROJECT_NAME")
                   or config.get("name")
                   or Path(options.project_directory or directory).name)
        if not isinstance(project, str):
            raise ValueError("Invalid development Compose project.")
        project = re.sub(r"[^a-z0-9_-]", "", project.lower())
        if not project:
            raise ValueError("Cannot determine the development Compose project.")
        name = project + "_" + logical
    if not isinstance(name, str) or not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9_.-]*", name):
        raise ValueError("Invalid development service volume name.")
    return name


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--engine", required=True)
    parser.add_argument("--compose", required=True)
    parser.add_argument("--file", required=True)
    parser.add_argument("--volume", action="append", help="Limit cleanup to selected volumes, preserving host data")
    parser.add_argument("--service", action="append", default=[], help="Limit container removal to selected services")
    args = parser.parse_args()
    try:
        clean(args)
    except ValueError as failure:
        print(str(failure), file=sys.stderr)
        return 1
    except (subprocess.CalledProcessError, OSError, KeyError, TypeError, yaml.YAMLError):
        print("Service data cleanup failed; no further cleanup attempted.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
