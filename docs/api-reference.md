---
title: API Reference (JavaDocs)
---

# API Reference (JavaDocs)

The full Javadoc API documentation for the OpenECPDS codebase — covering all public classes, interfaces, and packages.

<a href="../javadoc/index.html" class="md-button md-button--primary">Open JavaDocs :fontawesome-solid-arrow-up-right-from-square:</a>

!!! note "Availability"
    JavaDocs are generated separately from the documentation site.

    - **Built site** — `make docs` builds the site into `site/` and copies the
      JavaDocs into `site/javadoc/`. `make docs-publish` builds it the same way and
      publishes it to GitHub Pages.
    - **Release builds** — `make docs-embed` builds the site with its JavaDocs
      directly into the Monitor, so each release ships the documentation for its own
      version.
    - **Local preview** — `make docs-preview` generates the JavaDocs and serves the
      site together with them for testing. Running `mkdocs serve` directly does not
      include the JavaDocs.
