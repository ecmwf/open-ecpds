package ecmwf.ecpds.assistant;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Properties;
import java.util.Set;

record AssistantSettings(URI publicUrl, URI monitorUrl, String clientId, Path jwkSetFile, Path keyStore,
        Path passwordFile, URI modelBaseUrl, String modelName, Path apiKeyFile, String bindAddress, int port,
        int maxConcurrent, int maxSessions, int maxRequestBytes, int historyTurns, int timeoutSeconds,
        int requestsPerMinute, int maxToolCalls, int maxOutputTokens, boolean embedEnabled, boolean knowledgeOnly,
        boolean allowLocalModelHttp, boolean useMaxTokens) {
    static AssistantSettings load(Path file) throws Exception {
        var properties = new Properties();
        properties.load(new ByteArrayInputStream(read(file, 65536)));
        var knowledge = properties.getProperty("knowledge.only", "false");
        if (!"true".equals(knowledge) && !"false".equals(knowledge))
            throw new IllegalArgumentException("Invalid knowledge.only");
        boolean knowledgeOnly = Boolean.parseBoolean(knowledge);
        if (!knowledgeOnly && !"approved".equals(properties.getProperty("model.dataPolicy")))
            throw new IllegalArgumentException(
                    "Explicit model.dataPolicy=approved is required before sending operational data");
        var origin = origin(required(properties, "publicUrl"));
        var monitor = origin(required(properties, "monitorUrl"));
        if (origin.equals(monitor))
            throw new IllegalArgumentException("The assistant must have a separate HTTPS origin");
        var client = required(properties, "clientId");
        if (!client.matches("[A-Za-z0-9._:@-]{1,128}"))
            throw new IllegalArgumentException("Invalid clientId");
        var model = knowledgeOnly ? null : URI.create(required(properties, "model.baseUrl"));
        var localHttp = properties.getProperty("model.allowLocalHttp", "false");
        if (!"true".equals(localHttp) && !"false".equals(localHttp))
            throw new IllegalArgumentException("Invalid model.allowLocalHttp");
        if (!knowledgeOnly)
            validateModelUri(model, Boolean.parseBoolean(localHttp));
        var tokenParameter = properties.getProperty("model.tokenLimitParameter", "max_completion_tokens");
        if (!Set.of("max_tokens", "max_completion_tokens").contains(tokenParameter))
            throw new IllegalArgumentException("Invalid model.tokenLimitParameter");
        var embed = properties.getProperty("embed.enabled", "false");
        if (!"true".equals(embed) && !"false".equals(embed))
            throw new IllegalArgumentException("Invalid embed.enabled");
        if ("true".equals(embed) && origin.getHost().equalsIgnoreCase(monitor.getHost()))
            throw new IllegalArgumentException("Embedding requires distinct assistant and Monitor hostnames");
        return new AssistantSettings(origin, monitor, client, Path.of(required(properties, "jwkSetFile")),
                Path.of(required(properties, "tls.keyStore")), Path.of(required(properties, "tls.passwordFile")), model,
                knowledgeOnly ? null : required(properties, "model.name"),
                knowledgeOnly ? null : Path.of(required(properties, "model.apiKeyFile")),
                properties.getProperty("bindAddress", "127.0.0.1"),
                number(properties, "port", origin.getPort() < 0 ? 443 : origin.getPort(), 1, 65535),
                number(properties, "maxConcurrent", 4, 1, 32), number(properties, "maxSessions", 32, 1, 1024),
                number(properties, "maxRequestBytes", 8192, 1024, 65536), number(properties, "historyTurns", 6, 1, 16),
                number(properties, "timeoutSeconds", 45, 5, 120), number(properties, "requestsPerMinute", 10, 1, 60),
                number(properties, "maxToolCalls", 4, 1, 8), number(properties, "maxOutputTokens", 1024, 64, 4096),
                Boolean.parseBoolean(embed), knowledgeOnly, Boolean.parseBoolean(localHttp),
                "max_tokens".equals(tokenParameter));
    }

    static void validateModelUri(URI model, boolean allowLocalHttp) {
        if (model == null || model.getHost() == null || model.getUserInfo() != null || model.getQuery() != null
                || model.getFragment() != null || model.getPort() > 65535 || model.getPort() == 0)
            throw new IllegalArgumentException("Invalid model endpoint");
        if ("https".equals(model.getScheme()))
            return;
        if (allowLocalHttp && "http".equals(model.getScheme())
                && Set.of("localhost", "127.0.0.1", "[::1]", "host.docker.internal", "host.containers.internal")
                        .contains(model.getHost().toLowerCase(java.util.Locale.ROOT)))
            return;
        throw new IllegalArgumentException(
                "Model requires HTTPS, or explicit model.allowLocalHttp=true for a loopback/container-host endpoint");
    }

    String audience() {
        return publicUrl + "/api/";
    }

    String mcpAudience() {
        return monitorUrl + "/mcp/";
    }

    String callback() {
        return publicUrl + "/callback";
    }

    static URI origin(String text) {
        var uri = URI.create(text);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null || !uri.getRawPath().isEmpty()
                || uri.getPort() == 443)
            throw new IllegalArgumentException(
                    "Use an HTTPS origin without path, credentials or explicit default port");
        return uri;
    }

    static byte[] read(Path path, int maximum) throws Exception {
        try (var input = Files.newInputStream(path)) {
            var bytes = input.readNBytes(maximum + 1);
            if (bytes.length > maximum)
                throw new IllegalArgumentException("Configuration file exceeds its limit");
            return bytes;
        }
    }

    static String secret(Path path) throws Exception {
        var permissions = Files.getPosixFilePermissions(path);
        if (permissions.stream().anyMatch(Set.of(PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE,
                PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE)::contains))
            throw new IllegalArgumentException("Secret files must have owner-only permissions");
        var secret = new String(read(path, 4096), StandardCharsets.UTF_8).strip();
        if (secret.isEmpty() || secret.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid secret file");
        return secret;
    }

    private static String required(Properties properties, String key) {
        var value = properties.getProperty(key);
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Missing assistant setting: " + key);
        return value.strip();
    }

    private static int number(Properties properties, String key, int fallback, int minimum, int maximum) {
        var number = Integer.parseInt(properties.getProperty(key, Integer.toString(fallback)));
        if (number < minimum || number > maximum)
            throw new IllegalArgumentException("Invalid bound: " + key);
        return number;
    }
}
