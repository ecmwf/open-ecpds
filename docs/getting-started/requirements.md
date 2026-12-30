# System Requirements & Setup

OpenECPDS uses container technologies, which simplifies building and operating the
application across different environments. This allows for easy testing on laptops with
limited resources or scaling up for large deployments, such as the multi-system, multi-petabyte
setup described in [Infrastructure](../deployment/infrastructure.md).

## What you need

| I want to... | I need |
|---|---|
| Try OpenECPDS quickly | Docker only: see the [standalone container](standalone.md) |
| Submit files from a terminal | The [ecpds command-line client](ecpds-cli.md) (a download or a Docker image) |
| Build and develop the software | Docker, Git or a ZIP download of the source, and the [installation steps](installation.md) |
| Deploy on a cluster | A Kubernetes cluster and `kubectl`: see [Kubernetes](#kubernetes-optional) |

## Docker

OpenECPDS requires **Docker** to be installed and fully functional, with the default
Docker socket enabled:

> Settings → Advanced → **"Allow the default Docker socket to be used"**

On macOS, Docker Desktop provides the container runtime for Intel and Apple
Silicon hosts. On Windows, configure Docker Desktop with the WSL 2 backend
and host networking enabled.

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
It bundles three JVM services, MariaDB, FDB and OpenBao in a single container:

| Component | Heap / typical RAM |
|---|---|
| Master Server | up to 512 MB by default |
| Data Mover | up to 512 MB by default |
| Monitor Server | up to 512 MB by default |
| MariaDB | ~200–300 MB |
| FDB | Additional memory for the catalogue and store |
| OpenBao | Additional memory for the embedded vault |
| OS + supervisord | ~200 MB |

| Resource | Minimum | Recommended |
|---|---|---|
| RAM | 2 GB | 4 GB |
| Disk (image) | 7 GB | — |
| Disk (data volume) | 1 GB | 10 GB+ (grows with transfer data and logs) |
| Docker | 20.10+ | latest |

Actual memory use depends on transfer volume, metadata and enabled optional services.
Allocate resources for the intended workload. A model hosted alongside the
optional assistant requires additional resources.

## Next steps

**Quick start — try it now:**
The fastest way to explore OpenECPDS is the all-in-one standalone image — no build required:

→ [Standalone container](standalone.md)

**Full installation — build from source:**
If you want to run the full multi-container stack, contribute, or build custom images,
continue with the development container setup:

→ [Installation](installation.md)
