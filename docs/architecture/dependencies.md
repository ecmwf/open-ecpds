# Java Dependencies

This page lists key third-party Java libraries bundled with OpenECPDS, grouped by
functional area. It includes direct runtime dependencies and selected transitive
components where noted.

## Runtime Platform

| Requirement | Version | Purpose |
|---|---|---|
| [Oracle GraalVM](https://www.graalvm.org/) | 25.0.5.1 (Java 25.0.5.1+4) | Java runtime used by the OpenECPDS container images; Java 25 is required to run all components |

Development and application-image builds read SDKMAN Java `25.0.5.1-graal`
from `.devcontainer/java-version.env`, matching the Polyglot/Truffle libraries
selected by `graalvm.version` in `pom.xml`. Keep these versions aligned: the
embedded Graal compiler depends on Truffle runtime internals. Build the Java base
and application images for each target architecture.
Standalone builds evaluate JavaScript against the installed libraries to detect
an incompatible compiler/runtime before the image is created.

Oracle GraalVM is distributed under the
[GraalVM Free Terms and Conditions (GFTC)](https://www.oracle.com/downloads/licenses/graal-free-license.html),
not Community Edition's GPLv2 with the Classpath Exception. Review the GFTC
conditions for production use and redistribution, including the restriction on
charging fees associated with redistribution. The Polyglot library licenses below
are separate from the JDK distribution license.

---

## Web & HTTP Server

| Library | Version | License | Purpose |
|---|---|---|---|
| [Eclipse Jetty](https://eclipse.dev/jetty/) | 12.1.x | Apache 2.0 | Embedded HTTP/HTTPS server (EE11 for Monitor UI, EE10 for REST API and Data Portal, EE8 for WebDAV) |
| [Java Servlet API](https://jakarta.ee/) | 4.0.1 | EPL 2.0 | Servlet API for the WebDAV handler |
| [Jakarta Servlet API](https://jakarta.ee/) | 6.0.0 / 6.1.0 | EPL 2.0 | Servlet APIs for the Data Portal and Monitor UI |

---

## REST API

| Library | Version | License | Purpose |
|---|---|---|---|
| [Eclipse Jersey](https://eclipse-ee4j.github.io/jersey/) | 3.1.x | EPL 2.0 | JAX-RS implementation for the management REST API (`/ecpds/v1/`, served by the Monitor) and the Data Mover REST service |
| [Jakarta Annotation API](https://jakarta.ee/) | 2.1.1 | EPL 2.0 | Jakarta annotations used by Jersey |
| [Jackson Databind](https://github.com/FasterXML/jackson) | 2.18.x | Apache 2.0 | JSON serialisation / deserialisation for REST responses |

---

## Database & ORM

| Library | Version | License | Purpose |
|---|---|---|---|
| [Hibernate ORM](https://hibernate.org/orm/) | 7.4.17.Final | Apache 2.0 | JPA/ORM layer for all master server database access |
| [Hibernate JCache](https://hibernate.org/orm/) | 7.4.17.Final | Apache 2.0 | Second-level cache integration between Hibernate and EhCache |
| [Hibernate HikariCP](https://hibernate.org/orm/) | 7.4.17.Final | Apache 2.0 | HikariCP connection pool integration for Hibernate |
| [HikariCP](https://github.com/brettwooldridge/HikariCP) | 7.0.2 | Apache 2.0 | High-performance JDBC connection pool |
| [MariaDB JDBC Client](https://mariadb.com/kb/en/mariadb-connector-j/) | 3.5.x | LGPL 2.1 | Primary JDBC driver for MariaDB databases |
| [MySQL Connector/J](https://dev.mysql.com/downloads/connector/j/) | 9.3.x | GPL 2.0 | JDBC driver for MySQL databases |

---

## Caching

| Library | Version | License | Purpose |
|---|---|---|---|
| [EhCache](https://www.ehcache.org/) | 3.10.x | Apache 2.0 | JCache (JSR-107) provider used as Hibernate's second-level cache |
| [JAXB API](https://javaee.github.io/jaxb-v2/) | 2.3.1 | CDDL 1.1 | `javax.xml.bind` API required by EhCache XML config parsing |
| [JAXB Impl](https://eclipse-ee4j.github.io/jaxb-ri/) | 2.3.9 | CDDL 1.1 | JAXB 2.x runtime implementation required by EhCache |

---

## Security & Cryptography

| Library | Version | License | Purpose |
|---|---|---|---|
| [Bouncy Castle Provider](https://www.bouncycastle.org/) | 1.84+ | MIT | JCA/JCE cryptography provider (TLS, certificates, encryption) |
| [Bouncy Castle PKIX](https://www.bouncycastle.org/) | 1.84+ | MIT | X.509 certificate handling, PKIX path validation, CMS/SMIME |
| [Nimbus JOSE + JWT](https://connect2id.com/products/nimbus-jose-jwt) | 10.0.x | Apache 2.0 | JSON Web Tokens and keys: OpenID Connect login, tokens of the operational API and MCP service, Mover password envelope |

---

## SSH & SFTP

| Library | Version | License | Purpose |
|---|---|---|---|
| [Apache MINA SSHD (SFTP)](https://mina.apache.org/sshd-project/) | 2.19.x | Apache 2.0 | Embedded SFTP server for the Data Portal |
| [Apache MINA SSHD (SCP)](https://mina.apache.org/sshd-project/) | 2.19.x | Apache 2.0 | SCP transfer module support |
| [JSch (mwiede fork)](https://github.com/mwiede/jsch) | 2.27.x | BSD | SSH/SFTP client used for outbound SFTP transfers to remote hosts |

---

## File Transfer Protocols

| Library | Version | License | Purpose |
|---|---|---|---|
| [Apache FTPServer](https://mina.apache.org/ftpserver-project/) | 1.2.1 | Apache 2.0 | Embedded FTP/FTPS server for the Data Portal |
| [Apache FTPServer Ftplet API](https://mina.apache.org/ftpserver-project/) | 1.2.1 | Apache 2.0 | FTP server extension and session interfaces |
| [Apache MINA Core](https://mina.apache.org/) | 2.2.10 | Apache 2.0 | Network transport for the embedded FTP/FTPS server |
| [Apache Commons Net](https://commons.apache.org/proper/commons-net/) | 3.11.x | Apache 2.0 | FTP/FTPS client for outbound FTP transfers |
| [Jackrabbit WebDAV](https://jackrabbit.apache.org/jcr/components/jackrabbit-webdav-library.html) | 2.22.x | Apache 2.0 | WebDAV server (Data Portal) and client support |
| [LZ4 Java](https://github.com/lz4/lz4-java) | 1.8.1+ | Apache 2.0 | LZ4 fast compression for data transfer optimisation |

---

## Infrastructure Metadata

| Library | Version | License | Purpose |
|---|---|---|---|
| [SNMP4J](https://www.snmp4j.org/) | 3.13.1 | Apache 2.0 | Optional Master-side SNMP physical-location collection |

## Cloud Storage

| Library | Version | License | Purpose |
|---|---|---|---|
| [AWS SDK S3](https://aws.amazon.com/sdk-for-java/) | 2.46.x | Apache 2.0 | Amazon S3 transfer module and S3-compatible storage support |
| [AWS SDK STS](https://aws.amazon.com/sdk-for-java/) | 2.46.x | Apache 2.0 | AWS Security Token Service for temporary credential handling |
| [AWS SDK Apache Client](https://aws.amazon.com/sdk-for-java/) | 2.46.x | Apache 2.0 | Apache HTTP client backend for the AWS SDK |
| [Azure Core](https://github.com/Azure/azure-sdk-for-java) | 1.55.x | MIT | Azure SDK foundation |
| [Azure Core HTTP Netty](https://github.com/Azure/azure-sdk-for-java) | 1.15.x | MIT | Netty-based HTTP transport for the Azure SDK |
| [Azure Storage Blob](https://github.com/Azure/azure-sdk-for-java) | 12.30.x | MIT | Azure Blob Storage transfer module |
| [Azure Storage Common](https://github.com/Azure/azure-sdk-for-java) | 12.29.x | MIT | Shared Azure Storage primitives |
| [Azure Identity](https://github.com/Azure/azure-sdk-for-java) | 1.16.x | MIT | Azure managed identity and credential providers |
| [Google Cloud Storage](https://github.com/googleapis/java-storage) | (BOM) | Apache 2.0 | Google Cloud Storage transfer module |

---

## Messaging & MQTT

| Library | Version | License | Purpose |
|---|---|---|---|
| [HiveMQ Community Edition (Embedded)](https://github.com/hivemq/hivemq-community-edition) | 2025.3 | Apache 2.0 | Embedded MQTT broker for push notifications |
| [Eclipse Paho MQTT v5 Client](https://github.com/eclipse/paho.mqtt.java) | 1.2.5 | EPL 2.0 | MQTT v5 client for outbound notifications and subscriptions |

---

## MCP Service

| Library | Version | License | Purpose |
|---|---|---|---|
| [MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk) | 2.2.0 | MIT | Model Context Protocol server implementation for the [MCP service](../mcp.md) |
| [Spring AI MCP WebMVC](https://spring.io/projects/spring-ai) | 2.1.0 | Apache 2.0 | Servlet transport of the MCP service |
| [Project Reactor Core](https://projectreactor.io/) | 3.9.0 | Apache 2.0 | Reactive streams library required by the MCP SDK |
| [Jackson Databind 3](https://github.com/FasterXML/jackson) | 3.1.x | Apache 2.0 | JSON handling of the MCP service (the rest of OpenECPDS uses Jackson 2.18.x) |

---

## Logging

| Library | Version | License | Purpose |
|---|---|---|---|
| [Apache Log4j 2 Core](https://logging.apache.org/log4j/2.x/) | 2.26.x | Apache 2.0 | Logging implementation |
| [Apache Log4j 2 API](https://logging.apache.org/log4j/2.x/) | 2.26.x | Apache 2.0 | Logging API |
| [Log4j SLF4J Bridge](https://logging.apache.org/log4j/2.x/) | 2.26.x | Apache 2.0 | Routes SLF4J log calls to Log4j 2 |
| [Log4j 1.2 API Bridge](https://logging.apache.org/log4j/2.x/) | 2.26.x | Apache 2.0 | Routes Log4j 1.x API calls through Log4j 2 |
| [LMAX Disruptor](https://github.com/LMAX-Exchange/disruptor) | 4.0.0 | Apache 2.0 | High-throughput async logging queue used by Log4j 2 |
| [Apache Sling Commons Threads](https://sling.apache.org/) | 3.3.0 | Apache 2.0 | Thread pool management used by the logging subsystem |

---

## Scripting & Polyglot

| Library | Version | License | Purpose |
|---|---|---|---|
| [GraalVM Polyglot](https://www.graalvm.org/) | 25.0.5.1 | UPL 1.0 | Polyglot scripting host for user-defined JavaScript/Python scripts |
| [GraalVM JavaScript](https://www.graalvm.org/) | 25.0.5.1 | UPL 1.0 | JavaScript engine (metadata transformation scripts, rule evaluation) |
| [GraalVM Python](https://www.graalvm.org/) | 25.0.5.1 | UPL 1.0 | Python engine (user-defined data processing scripts) |

---

## Web interfaces

| Library | Version | License | Purpose |
|---|---|---|---|
| [Spring Framework](https://spring.io/projects/spring-framework) | 7.1.0 | Apache 2.0 | MVC web framework for the Monitor UI |
| [Jakarta Tags implementation](https://projects.eclipse.org/projects/ee4j.jstl) | 3.0.1 | EPL 2.0 or GPL 2.0 with Classpath Exception | JSTL tag library for Monitor and Data Portal JSP pages |
| [Jakarta Tags API](https://jakarta.ee/specifications/tags/) | 3.0.0 | EPL 2.0 or GPL 2.0 with Classpath Exception | JSTL specification API |

---

## Utilities

| Library | Version | License | Purpose |
|---|---|---|---|
| [Google Guava](https://github.com/google/guava) | (BOM) | Apache 2.0 | General-purpose utility library (collections, I/O, hashing) |
| [CommonMark Java](https://github.com/commonmark/commonmark-java) | 0.30.x | BSD 2-Clause | Renders Markdown messages (delay notifications, product status messages) as HTML and text |
| [Apache Commons IO](https://commons.apache.org/proper/commons-io/) | 2.20.x | Apache 2.0 | File and stream I/O utilities |
| [Apache Commons Lang](https://commons.apache.org/proper/commons-lang/) | 3.18.x | Apache 2.0 | String and object utilities |
| [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) | 1.27.x | Apache 2.0 | Archive and compression formats (tar, gz, bz2, zstd) |
| [Apache Commons CSV](https://commons.apache.org/proper/commons-csv/) | 1.14.x | Apache 2.0 | CSV parsing and formatting |
| [Apache Commons Collections](https://commons.apache.org/proper/commons-collections/) | 3.2.2 | Apache 2.0 | Extended Java collections framework |
| [Apache Commons Net](https://commons.apache.org/proper/commons-net/) | 3.11.x | Apache 2.0 | FTP, SMTP and other network protocol clients |
| [Apache HttpClient 5](https://hc.apache.org/httpcomponents-client-5.6.x/) | 5.6.x | Apache 2.0 | HTTP client used for outbound REST/web service calls |
| [Jsoup](https://jsoup.org/) | 1.23.x | MIT | HTML parsing and sanitisation |
| [Java Diff Utils](https://github.com/java-diff-utils/java-diff-utils) | 4.12 | Apache 2.0 | Diff / patch computation for configuration change tracking |
| [MaxMind GeoIP2](https://github.com/maxmind/GeoIP2-java) | 4.2.x | Apache 2.0 | IP geolocation for country/region resolution |
| [JavaMail (Sun)](https://javaee.github.io/javamail/) | 1.6.2 | CDDL 1.1 | E-mail notification delivery |
| [Kotlin stdlib](https://kotlinlang.org/) | 1.9.x | Apache 2.0 | Kotlin standard library (transitive, pulled in by HiveMQ) |
