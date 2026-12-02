package ecmwf.ecpds.assistant;

import java.nio.file.Path;

import javax.net.ssl.SSLContext;

/** Separate optional JVM: no Master or Monitor implementation dependencies. */
public final class AssistantMain {
    private AssistantMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1)
            throw new IllegalArgumentException("Usage: assistant /etc/ecpds/assistant.properties");
        var settings = AssistantSettings.load(Path.of(args[0]));
        var tls = SSLContext.getDefault();
        ChatEngine engine = settings.knowledgeOnly()
                ? new KnowledgeEngine(java.net.URI.create(settings.mcpAudience()), tls, settings.timeoutSeconds())
                : new SpringAiEngine(settings.modelBaseUrl(), settings.modelName(),
                        AssistantSettings.secret(settings.apiKeyFile()), java.net.URI.create(settings.mcpAudience()),
                        tls, settings.maxToolCalls(), settings.maxOutputTokens(), settings.timeoutSeconds(),
                        settings.allowLocalModelHttp(), settings.useMaxTokens());
        var server = new AssistantServer(settings, engine, tls);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (Exception ignored) {
                System.err.println("Assistant shutdown could not complete");
            }
        }, "assistant-shutdown"));
        server.start();
        server.join();
    }
}
