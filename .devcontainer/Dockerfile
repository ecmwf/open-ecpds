# Base image: Rocky Linux 9
FROM rockylinux/rockylinux:9.7

# Development container for OpenECPDS
LABEL maintainer="Laurent.Gougeon@ecmwf.int"

# Enable EPEL for extra packages
RUN dnf install -y epel-release && dnf update -y

# Install base development tools and utilities
RUN dnf groupinstall -y "Development Tools" && \
    dnf install -y \
        make rpm-build binutils joe file ftp awscli iputils net-tools \
        telnet clang-tools-extra gnupg2 ca-certificates sudo which unzip wget tar \
        openssl-devel nodejs gh jq ShellCheck iproute bind-utils nmap-ncat \
    && dnf clean all

# Install Docker CE (via official repository)
RUN dnf install -y yum-utils && \
    dnf config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo && \
    dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin && \
    dnf install -y python3-pip && \
    dnf clean all

# Install Mkdocs, documentation tools and development credential hashing
COPY requirements-dev-secrets.txt /tmp/requirements-dev-secrets.txt
RUN python3 -m pip install mkdocs mkdocs-material mkdocs-minify-plugin ghp-import \
        -r /tmp/requirements-dev-secrets.txt && \
    rm /tmp/requirements-dev-secrets.txt

# Install Playwright + Pillow for Monitor UI screenshot generation (docs-screenshots target)
RUN python3 -m pip install playwright pillow && \
    playwright install chromium

# Declare build argument for Ollama model names
ENV OLLAMA_FAST_MODEL_NAME=qwen2.5:7b-instruct-q4_K_M
ENV OLLAMA_DEEP_MODEL_NAME=llama3.1:70b-instruct-q4_K_M
ENV OLLAMA_EMBD_MODEL_NAME=mxbai-embed-large

# Install SDKMAN for GraalVM and Java
ENV SDKMAN_DIR=/root/.sdkman
ENV SDKMAN_MAVEN=3.9.9

COPY java-version.env /tmp/java-version.env
RUN curl -s "https://get.sdkman.io" | bash && \
    bash -c 'source /tmp/java-version.env && source "$SDKMAN_DIR/bin/sdkman-init.sh" && sdk install java "$SDKMAN_JDK"' && \
    bash -c "source $SDKMAN_DIR/bin/sdkman-init.sh && sdk install maven ${SDKMAN_MAVEN}" && \
    rm /tmp/java-version.env

# Set Java environment variables
ENV JAVA_HOME=$SDKMAN_DIR/candidates/java/current
ENV PATH=$JAVA_HOME/bin:$PATH

# Create the JDK Class-Data Archive
RUN java -Xshare:dump

# Re-enable disabled algorithms to allow connecting to low security sites
COPY java.security $JAVA_HOME/conf/security/

# Install kubectl (includes Kustomize)
ENV KUBECTL_VERSION=1.37.2

RUN if [ "$(uname -m)" = "aarch64" ]; then \
        curl -fsSL https://dl.k8s.io/release/v${KUBECTL_VERSION}/bin/linux/arm64/kubectl -o /usr/local/bin/kubectl; \
    else \
        curl -fsSL https://dl.k8s.io/release/v${KUBECTL_VERSION}/bin/linux/amd64/kubectl -o /usr/local/bin/kubectl; \
    fi && \
    chmod +x /usr/local/bin/kubectl

# Set VS Code dev container environment variable
ENV IN_DEV_CONTAINER=true

# Install GitHub Copilot CLI
RUN curl -fsSL https://gh.io/copilot-install | bash

# Install Anthropic Claude Code CLI
RUN curl -fsSL https://claude.ai/install.sh | bash

# Optional: clean up DNF caches
RUN dnf clean all
