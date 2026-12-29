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

# Install the Swift toolchain (used to check the Swift code of the mobile application outside Xcode). There is no
# Rocky Linux build, so use the Amazon Linux 2023 one, which has the same C library version. The archive is verified
# against the Swift project's release keys before it is unpacked.
ENV SWIFT_VERSION=6.4.4

RUN dnf install -y --enablerepo=crb libcurl-devel libedit libuuid libxml2-devel ncurses-compat-libs libbsd sqlite \
        zlib-devel tzdata glibc-static libstdc++-static && \
    if [ "$(uname -m)" = "aarch64" ]; then SWIFT_PLATFORM=amazonlinux2023-aarch64; else SWIFT_PLATFORM=amazonlinux2023; fi && \
    SWIFT_URL=https://download.swift.org/swift-${SWIFT_VERSION}-release/${SWIFT_PLATFORM}/swift-${SWIFT_VERSION}-RELEASE/swift-${SWIFT_VERSION}-RELEASE-${SWIFT_PLATFORM}.tar.gz && \
    export GNUPGHOME="$(mktemp -d)" && chmod 700 "$GNUPGHOME" && \
    curl -fsSL "$SWIFT_URL" -o /tmp/swift.tar.gz && \
    curl -fsSL "$SWIFT_URL.sig" -o /tmp/swift.tar.gz.sig && \
    curl -fsSL https://www.swift.org/keys/all-keys.asc -o /tmp/swift-keys.asc && \
    gpg --quiet --import /tmp/swift-keys.asc && \
    gpg --verify /tmp/swift.tar.gz.sig /tmp/swift.tar.gz && \
    mkdir -p /opt/swift && tar -xzf /tmp/swift.tar.gz -C /opt/swift --strip-components=1 && \
    for tool in swift swiftc swift-build swift-package swift-test sourcekit-lsp; do \
        ln -sfn /opt/swift/usr/bin/$tool /usr/local/bin/$tool; \
    done && \
    rm -rf "$GNUPGHOME" /tmp/swift.tar.gz /tmp/swift.tar.gz.sig /tmp/swift-keys.asc && \
    swift --version && \
    dnf clean all

# Set VS Code dev container environment variable
ENV IN_DEV_CONTAINER=true

# Install GitHub Copilot CLI
RUN curl -fsSL https://gh.io/copilot-install | bash

# Install Anthropic Claude Code CLI
RUN curl -fsSL https://claude.ai/install.sh | bash

# Optional: clean up DNF caches
RUN dnf clean all
