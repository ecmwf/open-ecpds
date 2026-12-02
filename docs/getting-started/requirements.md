# System Requirements & Setup

OpenECPDS uses container technologies, which simplifies building and operating the
application across different environments. This allows for easy testing on laptops with
limited resources or scaling up for large deployments involving hundreds of systems and
petabytes of data.

## Docker

OpenECPDS requires **Docker** to be installed and fully functional, with the default
Docker socket enabled:

> Settings → Advanced → **"Allow the default Docker socket to be used"**

The build and run process has been tested on:

- **Linux**
- **macOS** (Intel / Apple Silicon)

…using **Docker Desktop v4.61.0**. It has also been reported to work on **Windows** with
the WSL 2 backend and the host networking option enabled.

## Kubernetes (optional)

The Kubernetes manifests are maintained directly and rendered with Kustomize
through `kubectl`. The deployment Makefile also needs Python 3 and PyYAML.

Use a reachable Kubernetes cluster selected by your kubeconfig context.
For a local Docker Desktop cluster, enable Kubernetes in Docker Desktop:

> Settings → Kubernetes → **"Enable Kubernetes"**

Check the selected context with `kubectl config current-context` and connectivity
with `kubectl cluster-info`. Use the cluster provider's configuration; a Docker
Desktop endpoint is not required for other Kubernetes deployments.

See [Deploying on Kubernetes](../deployment/kubernetes.md) for the full deployment
workflow.

## Hardware resources

| Resource | Minimum |
|----------|---------|
| RAM | 3 GB available (default setup) |
| Disk | At least 15 GB for the development and application containers |

The disk space required depends on the size of the data you expect to handle, but at
least 15 GB is essential for the development and application containers.

## Standalone image resources

The standalone image is the quickest way to try OpenECPDS without building anything.
It bundles three JVM services, MariaDB and OpenBao in a single container:

| Component | Heap / typical RAM |
|---|---|
| Master Server | up to 1 GB (`-Xmx1G`) |
| Data Mover | up to 1 GB (`-Xmx1G`) |
| Monitor Server | up to 1 GB (`-Xmx1G`) |
| MariaDB | ~200–300 MB |
| OpenBao | Additional memory for the embedded vault |
| OS + supervisord | ~200 MB |

| Resource | Minimum | Recommended |
|---|---|---|
| RAM | 2 GB | 4 GB |
| Disk (image) | 4.5 GB | — |
| Disk (data volume) | 1 GB | 10 GB+ (grows with transfer data and logs) |
| Docker | 20.10+ | latest |

Actual memory use depends on transfer volume, metadata and enabled optional services.
Use the recommended allocation for evaluation and measure the intended workload;
these values are not production capacity guarantees. A model hosted alongside the
optional assistant requires additional resources.

## GitHub Copilot CLI (development container)

The GitHub Copilot CLI is installed in the development container. To use it, you must
configure a GitHub Personal Access Token (PAT).

Instructions on how to create the required PAT are available in the official
documentation: [https://github.com/github/copilot-cli](https://github.com/github/copilot-cli)

The token must be provided via the environment variable `GH_TOKEN` (preferred) or
`GITHUB_TOKEN` **before** creating or logging into the development container.

## Next steps

**Quick start — try it now:**
The fastest way to explore OpenECPDS is the all-in-one standalone image — no build required:

→ [Standalone container](standalone.md)

**Full installation — build from source:**
If you want to run the full multi-container stack, contribute, or build custom images,
continue with the development container setup:

→ [Installation](installation.md)
