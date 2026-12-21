# Documentation-only assistant mode

This opt-in mode provides deterministic documentation lookup through the
existing Chat API and browser page. It does **not** call a model or expose
operational tools. It is separate from the default model-based assistant: one
assistant instance runs one mode, and switching modes requires a restart and
new consent.

The documentation is the one packaged into the Monitor's MCP runtime at build
time (see "Documentation tools" in `docs/mcp.md`), so nothing has to be
provisioned. The Monitor offers it by default (`knowledge.enabled` is `true`
unless switched off in `mcp.properties`) and needs `assistant.enabled=true`.
No client, redirect URI or destination list is configured: the assistant signs
in through the Monitor widget like the model-based assistant and receives a
short-lived session token bound to the signed-in web user's Monitor session.

In the assistant properties, set `knowledge.only=true` in addition to the
usual HTTPS origins, listener and TLS settings. No model endpoint, API key,
model name or provider-data approval is needed in this mode because no
provider is contacted. The default `knowledge.only=false` keeps the
model-based mode, which can also use the documentation tools.

In chat, use `Search documentation for: <text>` or
`Search source for: <text>`. The lookup uses one bounded ranked search page of
up to five passages. Evidence is typed as `knowledge` and carries the build
(software version), repository path, page title, section, inclusive line range
and untrusted text. It has no destination link. Missing or malformed evidence
produces an unavailable answer, not an empty successful result. `truncated`
indicates more results may exist; this mode does not provide continuation, use
an MCP client for other pages.

Indexed text is displayed as text, not instructions, and is never passed to a
model in this mode. It is reference material, not proof of effective runtime
configuration or incident cause. Existing links inside source documents may
target a moving branch and are not pinned citations.
