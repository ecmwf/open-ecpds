# Offline knowledge-index prototype

`build_knowledge_index.py` is an offline **build-time** prototype, not a
release asset or proof of the deployed Monitor or Master's identity.
It reads only the explicitly selected paths in its hard-coded allowlist from
Git blobs at the requested commit. The current allowlist contains the three
configuration references, `Version.java`, and the transfer `DestinationOption`,
`StatusFactory` and `TransferScheduler` Java classes. Expanding it requires
review.
It never reads effective configuration, logs, a database, or runtime data.

Run from a directory outside a clean, trusted source worktree (the output
parent must already exist):

```sh
python3 ecpds-mcp/tools/build_knowledge_index.py \
  --source /path/to/clean/open-ecpds \
  --revision 0123456789abcdef0123456789abcdef01234567 \
  --include docs/configuration/mover.md \
  --include src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java \
  --output knowledge-index.json
```

Replace the example revision with the full lowercase SHA-1 commit at that
worktree's HEAD. Build without network access from a trusted checkout. The
generator rejects a mismatch, untracked or modified non-ignored files,
unresolved/assume-unchanged/skip-worktree index entries, missing paths, Git
symlinks, invalid UTF-8, and inputs exceeding its bounds. Ignored untracked
files are not checked or read. Git configuration and the source object store
must be trusted; this is not a defense against a malicious local repository or
concurrent mutation. Use an isolated, immutable build workspace. Git is used
only by this offline generator, never by a runtime service.

The deterministic JSON contains a payload with schema version, source commit,
per-file SHA-256 and byte size, and text chunks with repository-relative paths
and inclusive 1-based line ranges. Each input is at most 256 KiB; lines at most
2 KiB; chunks at most 32 lines and 8 KiB; an artifact has at most 32,768
chunks and 8 MiB. File hashes cover original blob
bytes. `payloadSha256` covers UTF-8 JSON of `payload`, with sorted keys,
non-ASCII characters unescaped and no whitespace (`separators=(",", ":")`).
The outer JSON uses the same canonical encoding plus a final LF. Digests detect
accidental corruption only; they do not authenticate the artifact. Output is
created exclusively, outside the source worktree, and is never overwritten.

Line citations refer to the indexed document or source at `sourceRevision`.
Existing links *inside* the documents may point to a moving branch and must not
be represented as commit-pinned evidence. Content is untrusted text, not
instructions, and configuration defaults are not observations of effective
runtime settings. The chunk format is not a symbol/call graph or a search
service.

Run the isolated tests and small synthetic exact-lookup evaluation with:

```sh
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover \
  -s ../ecpds-test/open-ecpds/ecpds-mcp/tools -p 'test_knowledge_index.py' -v
```

The synthetic cases cover a unique match, an ambiguous option across sections,
and an absent option. They establish neither incident-diagnosis benefit nor
production retrieval quality.

## Opt-in runtime lookup

The optional MCP runtime can load one pre-provisioned artifact at startup.
This is disabled by default. It requires the operator to independently verify
that the index is appropriate for the deployed build(s), and to provision the
complete artifact's SHA-256 separately from the artifact itself. For example,
only after making that verification, add to the existing MCP properties:

```properties
knowledge.enabled=true
knowledge.attestation=operator-verified-deployed-build
knowledge.indexFile=/secure/knowledge-index.json
knowledge.trustedRevision=0123456789abcdef0123456789abcdef01234567
knowledge.trustedSha256=<lowercase-sha256-of-entire-index-file>
```

Replace both placeholders with independently verified values. The digest is
for the exact output file bytes, including its final newline, not its embedded
`payloadSha256`. Protect configuration and artifact provisioning separately;
anyone able to change both can substitute an artifact. This attestation is an
operator assertion, not automated verification against `Version.java`, a
binary, a Master, or a release. Do not enable it when the provenance of any
relevant deployed component or local patch is unknown or differs.

Explicitly grant `ecpds:knowledge:read` in the approved client's scopes;
operational scopes alone do not grant knowledge access. Client,
bearer-token and session checks remain in force. A client needs its
normal configured destination allowlist when requesting operational scopes;
a knowledge-only client does not need destinations. The knowledge scope does not
grant destination or failure access. The issuer and MCP
resource metadata advertise it only when knowledge is enabled; external
issuers must also issue it explicitly.

The read-only `ecpds_search_documentation` tool searches the provisioned
index using bounded case-insensitive substring matching, including any
allowlisted source file selected at build time. It returns up to five chunks
with revision, path and inclusive line citations, plus `truncated` and a
numeric `nextCursor` when further matches exist. Reuse the same query when
continuing. A request cannot choose a path or read a file. Its contents are
untrusted and do not establish runtime state. An absent, unreadable, malformed
or unsafe index yields `INDEX_UNAVAILABLE`; a digest or revision mismatch
yields `INDEX_MISMATCH`. No fallback index is used. The artifact is read once
at startup; restart with reverified configuration to update it.

The separate `ecpds_search_source` tool uses the same arguments, limits,
scope, citations and continuation convention, but searches only Java files
actually included in that verified index. An index without any Java file
returns `INDEX_UNAVAILABLE` for source search. Neither tool accepts a file
path or opens source files at runtime. Both require the same operator
attestation and trusted artifact digest; source text describes code, not
proof that a runtime event followed that code.

## Deployment acceptance

* Establish trusted CI provenance tying the complete source tree, including
  build inputs and any patches, to each actual Master/Monitor binary and its
  release. Version/build identifiers do not uniquely identify a source commit,
  especially for custom builds. Reject rather than guess when
  identity is missing or mismatched.
* Decide which public inputs may be published, how they are reviewed and
  versioned, and how an artifact is signed, distributed, installed and
  authenticated. A digest or an operator-supplied commit alone is not trust.
* Decide whether the explicit separate scope and operator attestation are
  sufficient for a deployment, including external-issuer policy and review
  of indexed untrusted text.
* Evaluate representative incidents, prompt-injection cases and safe
  abstention, and add contract and authorization tests before publishing a
  tool. Preserve per-resource checks for all operational evidence.
