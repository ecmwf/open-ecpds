# Knowledge-only assistant mode

This opt-in mode provides deterministic documentation lookup through the
existing Chat API and browser page. It does **not** call a model or expose
operational tools. It is separate from the default operational assistant: one
assistant instance runs one mode, and switching modes requires a restart and
new consent. Mixed operational/knowledge conversations are not implemented.

First provision and enable the Monitor's operator-attested knowledge index as
described in `ecpds-mcp/tools/README.md` and `docs/mcp.md`. Only enable it
after independently verifying the deployed components' exact source
provenance and separately trusting the artifact digest. The assistant trusts
the configured Monitor and its authenticated MCP result; it does not verify
deployed binaries or infer a source revision from the version/date.

Enable the knowledge index in the Monitor's MCP configuration
(`knowledge.enabled=true` with its attestation and digest settings, see
`docs/mcp.md`) and `assistant.enabled=true`. No client, redirect URI or
destination list is configured: the assistant signs in through the Monitor
widget like the operational assistant and receives a short-lived session token
bound to the signed-in web user's Monitor session. The Monitor grants the
knowledge scope to assistant session tokens only when the index is enabled;
personal tokens never receive it.

In the assistant properties, set `knowledge.only=true` in addition to the
usual HTTPS origins, listener and TLS settings. No
model endpoint, API key, model name or provider-data approval is needed in
this mode because no provider is contacted. The default `knowledge.only=false`
preserves the operational mode and its existing model-data approval.
The assistant is used inside the Monitor widget, as in the operational mode.

In chat, use `Search documentation for: <exact text>` or
`Search source for: <exact text>`. Source search covers only explicitly
indexed Java files, not arbitrary paths. The lookup uses one
bounded case-insensitive search page of up to five chunks. Evidence is typed
as `knowledge` and carries the operator-attested revision, repository path,
inclusive line range and untrusted text. It has no destination link. Missing,
mismatched or malformed evidence produces an unavailable answer, not an empty
successful result. A zero-match result covers only the selected indexed files;
`truncated` indicates more results may exist. This assistant mode does not yet
provide continuation; use a separately authorized MCP client for other pages.

Indexed text is displayed as text, not instructions, and is never passed to a
model in this mode. It is reference material, not proof of effective runtime
configuration or incident cause. Existing links inside source documents may
target a moving branch and are not pinned citations.
