# Support Materials

A range of resources is available to help you work with OpenECPDS.

## Getting help

- **Questions, bugs and feature requests:** open an issue in the
  [OpenECPDS issue tracker](https://github.com/ecmwf/open-ecpds/issues). See
  [Reporting issues](contributing.md#reporting-issues) for what to include.
- **Security vulnerabilities:** do not use the public issue tracker. Report them
  privately with a
  [GitHub Security Advisory](https://github.com/ecmwf/open-ecpds/security/advisories/new).
- **Releases:** the latest release is listed at
  [github.com/ecmwf/open-ecpds/releases](https://github.com/ecmwf/open-ecpds/releases).
  Security fixes are made on `master` and published in the latest release.

## Javadoc API documentation

You can access the Javadoc API documentation for OpenECPDS at the following link:
[Javadocs](https://ecmwf.github.io/open-ecpds/javadoc/). This comprehensive documentation
provides detailed information about the classes, methods, and functionalities available,
serving as a valuable resource for developers.

## Editor options

The file `Options.md` at the root of the repository lists every option that can be written
in the **Properties** field of a Host, a Destination, a Data User or a Web User, with a
description, grouped by transfer module or feature. The same descriptions appear in the
option guides of the Monitor.

The [Transfer Modules](transfer-modules/index.md) reference in this site documents the
per-module options (e.g. FTP, SFTP, S3) extracted from the in-app configuration guides.

## Presentation poster

A comprehensive **OpenECPDS Presentation Poster** is available in the project repository
(`Poster.pdf`). This poster provides an accessible, high-level overview of the system,
including its purpose, key features and architecture. It also includes visual diagrams,
usage statistics, and long-term trends to help new users, partners, and stakeholders
quickly understand what OpenECPDS does, who it serves, and how it supports large-scale
data acquisition and dissemination. It is an ideal entry point for anyone discovering the
platform or looking for a concise summary of its capabilities.

## Development tools and dependencies

The development container pins the Java and build tools below. Docker is
provided by the host; see [System Requirements](getting-started/requirements.md)
for the container-runtime requirements.

| Tool | Version | Use |
|------|---------|-----|
| Oracle GraalVM | 25.0.5.1 | Java runtime and build toolchain |
| Maven | 3.9.9 | Java builds |
| kubectl | 1.37.2 | Optional Kubernetes deployment |

The optional Master GeoIP feature uses a GeoLite2-City database. Run
`make get-geodb` from the repository root (it needs `wget` and `gunzip`) to fetch the
current database file to `etc/master/conf/GeoLite2-City.mmdb`.

To generate the dependency license inventory, run this from the repository root
inside the development container:

```bash
make get-licenses
```

The inventory is written to the repository's `licenses-cache/` directory.
Image builds copy the inventory and the `AUTHORS`, `LICENSE.txt`, `NOTICE` and
`VERSION` files into the image.

## Related

- [Contributing](contributing.md)
- [Changelog](changelog.md)
- [Glossary](glossary.md)
