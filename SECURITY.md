# Reporting of Security Vulnerabilities

If you discover a security vulnerability in OpenECPDS, we would appreciate a non-public disclosure.
Please report it privately by creating a
**[Security Advisory on GitHub](https://github.com/ecmwf/open-ecpds/security/advisories/new)**.
The [issue tracker](https://github.com/ecmwf/open-ecpds/issues) is public: please do not describe a
vulnerability there.

For anything that is not a vulnerability (questions, bugs, hardening suggestions), open a normal issue.

## Supported versions

Security fixes are made on `master` and released in the latest release. Please check that the problem is
reproducible on the latest release or on `master` before reporting it. Releases are listed at
<https://github.com/ecmwf/open-ecpds/releases>.

## Scope

The Master, the Data Movers, the Monitor (web interface, the MCP service and the REST APIs) and the Data
Portal. A vulnerability is a way to break a documented security boundary, for example:

- reading or changing something that the Web Categories, Web Resources or Data Policies of the account do not allow;
- an access token reaching more than its owner can see, or changing anything (the MCP service and the operational
  REST API are read-only);
- pairing a mobile application to an account without the account owner typing the code and approving, or reading a
  token that was sealed for a paired application;
- obtaining a stored credential, a token secret or a private key;
- bypassing authentication, the TLS or control-channel protection, or the rotation grants;
- running code or reading files on a Master, a Data Mover or the Monitor host as an unprivileged user.

## Requirements for a valid report

- Please state the OpenECPDS version and how it is deployed (standalone image, container, RPM).
- Please provide a minimal, step-by-step reproducer that works end to end, and say which documented
  security boundary it breaks. Paste scripts in the report rather than attaching large archives.
- Please do not include real credentials, tokens or production data in the report.
- Please test only on an installation you own. Do not test against systems you do not own, including
  ECMWF's operational services.
- Please do not disclose the issue publicly before an agreed disclosure date. We will keep you informed,
  credit you if you wish, and publish an advisory when a fix is available.

## What is not a vulnerability

- Behaviour that the documentation describes, such as database-stored Host passwords being kept in plaintext
  ([Master configuration](https://ecmwf.github.io/open-ecpds/configuration/master/)), plaintext rotation callbacks
  when TLS is not required, or the self-signed certificates and evaluation credentials of the
  [standalone image](https://ecmwf.github.io/open-ecpds/getting-started/standalone/), which is not meant for production.
- Actions that need an administrator account of the Monitor, or write access to the Master configuration or the database.
- Reports without a reproducer, such as unverified output of a scanner.
- Weaknesses in a dependency that OpenECPDS does not use in a vulnerable way: please report these to the dependency.

Please understand that the maintainers triage reports on a best-effort basis and cannot guarantee a fixed
timeline for a fix. Advisories and any CVE identifiers are decided by the maintainers.
