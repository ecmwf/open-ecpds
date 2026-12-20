FROM open-ecpds/java:graalvm

ARG TAG
ENV TAG=${TAG}

LABEL maintainer="Laurent.Gougeon@ecmwf.int"
LABEL org.opencontainers.image.source="https://github.com/ecmwf/open-ecpds"
LABEL org.opencontainers.image.description="OpenECPDS Monitor"

# Container specific
ENV CONTAINER=podman
ENV CONSOLE_LOG_LEVEL=off

# OpenECPDS Monitor Profile
ENV ALLOCATED_MEMORY=1G
ENV EXTERNAL_ADDRESS=0.0.0.0
ENV INTERNAL_ADDRESS=localhost
ENV MASTER_ADDRESS=localhost
ENV KEYSTORE_PASSWORD=""
ENV CLI_SHARED_SECRET=""
# MCP starts automatically when its runtime is installed and the public URL is known.
ENV MCP_CONFIG=/etc/ecpds/mcp.properties
ENV MONITOR_PUBLIC_URL=""
ENV USE_CACHE=no
ENV MASTER_URL_LIST=""
ENV DEFAULT_SOURCE_HOST_ID=""
ENV MONITOR_NICKNAME="PDS"
ENV MONITOR_TITLE="Personal Data Store"
ENV MONITOR_COLOR="#0079d3"
# Optional JMX export (see docs/monitoring/jmx-export.md) - unset by default,
# leaving no JMX agent attached.
ENV USE_JCONSOLE=""
ENV JOLOKIA_PORT=""
ENV JOLOKIA_HOST=""
ENV JOLOKIA_USER=""
ENV JOLOKIA_PASSWORD=""
ENV PROMETHEUS_JMX_PORT=""
ENV PROMETHEUS_JMX_HOST=""
ENV PORT_CALLBACK=8600
ENV PORT_HTTPS=8443
ENV PORT_MASTER=9600
ENV LOG_ROLLOVER_SIZE_MAX=100MB
ENV LOG_ROLLOVER_SIZE_KEEP=20
ENV LOG_LEVEL=warn

# Add OpenECPDS rpms
COPY rpms/ecpds-common-${TAG}.noarch.rpm rpms/ecpds-monitor-${TAG}.noarch.rpm ./

# Install OpenECPDS rpms
RUN for package in ./*.rpm; do \
        rpm -qpl "$package" > /tmp/ecpds-rpm-files || exit 1; \
        if grep -Eq '(^|/)id_(rsa|dsa|ecdsa|ed25519)(\.pub)?$|\.(key|pem|p12|pfx|jks|keystore)$' /tmp/ecpds-rpm-files; then \
            echo "Refusing RPM containing key or keystore material: $package" >&2; exit 1; \
        fi; \
    done && rm /tmp/ecpds-rpm-files && \
    yum install -d1 -y ecpds-common-${TAG}.noarch.rpm ecpds-monitor-${TAG}.noarch.rpm && \
    yum clean all && rm -f ecpds-common-${TAG}.noarch.rpm ecpds-monitor-${TAG}.noarch.rpm

# Mountable volumes
VOLUME /var/log/ecpds/monitor
VOLUME /var/tmp/ecpds/monitor
VOLUME /var/lib/ecpds/monitor

# Expose the ports
EXPOSE 8600 8080 8443

# Start OpenECPDS services
ENTRYPOINT ["/usr/local/ecpds/monitor/sh/monitor","start"]
