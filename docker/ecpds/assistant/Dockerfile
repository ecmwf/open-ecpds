ARG JAVA_IMAGE
FROM ${JAVA_IMAGE}

LABEL org.opencontainers.image.source="https://github.com/ecmwf/open-ecpds"
LABEL org.opencontainers.image.description="Optional isolated OpenECPDS model/chat assistant"

COPY --chown=12004:12004 ecpds-ai-assistant/target/assistant/ /opt/ecpds-assistant/
USER 12004:12004
ENV HOME=/tmp
RUN java -version
EXPOSE 8444
ENTRYPOINT ["/opt/ecpds-assistant/bin/assistant"]
CMD ["/etc/ecpds/assistant.properties"]
