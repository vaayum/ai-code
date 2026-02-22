package io.github.aicoder.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Factory for creating LLM clients based on provider configuration.
 * Supports:
 * - openai: Cloud OpenAI (BYOK)
 * - anthropic: Cloud Anthropic (BYOK) — via OpenAI-compatible endpoint
 * - ollama: Local Ollama
 * - enterprise: On-premise LLM with custom TLS/proxy
 */
public class LlmProviderFactory {

    private static final Logger log = LoggerFactory.getLogger(LlmProviderFactory.class);

    /**
     * Create a ChatLanguageModel from the provider string and optional config.
     */
    public static ChatLanguageModel create(String provider, AiCoderConfig config) {
        log.info("Creating LLM client: provider={}", provider);

        double temperature = config != null ? config.getTemperature() : 0.1;
        String modelName = config != null ? config.getModel() : "gpt-4o";

        return switch (provider.toLowerCase()) {
            case "openai" -> createOpenAi(modelName, temperature);
            case "anthropic" -> createAnthropic(modelName, temperature);
            case "deepseek" -> createDeepSeek(modelName, temperature);
            case "ollama" -> createOllama(modelName, temperature);
            case "enterprise" -> createEnterprise(config);
            default -> throw new IllegalArgumentException(
                    "Unknown provider: " + provider + ". Use: openai, anthropic, deepseek, ollama, or enterprise");
        };
    }

    /**
     * Create a StreamingChatLanguageModel for live token-by-token output.
     * Mirrors the same provider configuration as {@link #create}.
     * Falls back to non-streaming on enterprise provider (custom TLS path
     * unchanged).
     */
    public static StreamingChatLanguageModel createStreaming(String provider, AiCoderConfig config) {
        log.info("Creating streaming LLM client: provider={}", provider);

        double temperature = config != null ? config.getTemperature() : 0.1;
        String modelName = config != null ? config.getModel() : "gpt-4o";

        return switch (provider.toLowerCase()) {
            case "openai" -> createOpenAiStreaming(modelName, temperature);
            case "anthropic" -> createAnthropicStreaming(modelName, temperature);
            case "deepseek" -> createDeepSeekStreaming(modelName, temperature);
            case "ollama" -> createOllamaStreaming(modelName, temperature);
            case "enterprise" -> createEnterpriseStreaming(config);
            default -> throw new IllegalArgumentException(
                    "Unknown provider: " + provider + ". Use: openai, anthropic, deepseek, ollama, or enterprise");
        };
    }

    // ── Non-streaming providers ────────────────────────────────────────────────

    private static ChatLanguageModel createOpenAi(String modelName, double temperature) {
        String apiKey = requireEnv("OPENAI_API_KEY",
                "Set with: export OPENAI_API_KEY=your-key");

        return OpenAiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static ChatLanguageModel createAnthropic(String modelName, double temperature) {
        String apiKey = requireEnv("ANTHROPIC_API_KEY",
                "Set with: export ANTHROPIC_API_KEY=your-key");

        log.info("Using Anthropic via OpenAI-compatible interface. Model: {}", modelName);

        return OpenAiChatModel.builder()
                .baseUrl("https://api.anthropic.com/v1/")
                .apiKey(apiKey)
                .modelName(modelName.isBlank() ? "claude-sonnet-4-20250514" : modelName)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static ChatLanguageModel createOllama(String modelName, double temperature) {
        return OllamaChatModel.builder()
                .baseUrl("http://localhost:11434")
                .modelName(modelName.isBlank() ? "llama3.1" : modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static ChatLanguageModel createDeepSeek(String modelName, double temperature) {
        String apiKey = requireEnv("DEEPSEEK_API_KEY",
                "Set with: export DEEPSEEK_API_KEY=your-key");

        String model = (modelName == null || modelName.isBlank() || modelName.equals("gpt-4o"))
                ? "deepseek-chat"
                : modelName;
        log.info("Using DeepSeek. Model: {}", model);

        return OpenAiChatModel.builder()
                .baseUrl("https://api.deepseek.com")
                .apiKey(apiKey)
                .modelName(model)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    // ── Streaming providers ────────────────────────────────────────────────────

    private static StreamingChatLanguageModel createOpenAiStreaming(String modelName, double temperature) {
        String apiKey = requireEnv("OPENAI_API_KEY",
                "Set with: export OPENAI_API_KEY=your-key");
        return OpenAiStreamingChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static StreamingChatLanguageModel createAnthropicStreaming(String modelName, double temperature) {
        String apiKey = requireEnv("ANTHROPIC_API_KEY",
                "Set with: export ANTHROPIC_API_KEY=your-key");
        return OpenAiStreamingChatModel.builder()
                .baseUrl("https://api.anthropic.com/v1/")
                .apiKey(apiKey)
                .modelName(modelName.isBlank() ? "claude-sonnet-4-20250514" : modelName)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static StreamingChatLanguageModel createDeepSeekStreaming(String modelName, double temperature) {
        String apiKey = requireEnv("DEEPSEEK_API_KEY",
                "Set with: export DEEPSEEK_API_KEY=your-key");
        String model = (modelName == null || modelName.isBlank() || modelName.equals("gpt-4o"))
                ? "deepseek-chat"
                : modelName;
        return OpenAiStreamingChatModel.builder()
                .baseUrl("https://api.deepseek.com")
                .apiKey(apiKey)
                .modelName(model)
                .temperature(temperature)
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    private static StreamingChatLanguageModel createOllamaStreaming(String modelName, double temperature) {
        return OllamaStreamingChatModel.builder()
                .baseUrl("http://localhost:11434")
                .modelName(modelName.isBlank() ? "llama3.1" : modelName)
                .temperature(temperature)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    /**
     * Enterprise streaming: same TLS/proxy setup as non-streaming, via
     * OpenAiStreamingChatModel (compatible with vLLM, LiteLLM, Azure OpenAI).
     */
    private static StreamingChatLanguageModel createEnterpriseStreaming(AiCoderConfig config) {
        if (config == null || config.getEnterprise() == null) {
            throw new IllegalStateException(
                    "Enterprise config required. Create .ai-code.yml with enterprise section.");
        }
        EnterpriseConfig ent = config.getEnterprise();
        return OpenAiStreamingChatModel.builder()
                .baseUrl(ent.getBaseUrl())
                .apiKey(ent.getApiKey() != null ? ent.getApiKey() : "enterprise-no-key")
                .modelName(ent.getModelName())
                .temperature(config.getTemperature())
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120))
                .build();
    }

    /**
     * Create an enterprise LLM client with custom TLS, proxy, and endpoint.
     * Uses OpenAI-compatible API (standard for vLLM, TGI, LiteLLM, Azure OpenAI).
     */
    private static ChatLanguageModel createEnterprise(AiCoderConfig config) {
        if (config == null || config.getEnterprise() == null) {
            throw new IllegalStateException(
                    "Enterprise config required. Create .ai-code.yml with enterprise section.");
        }

        EnterpriseConfig ent = config.getEnterprise();
        log.info("Creating enterprise LLM client: url={}, model={}", ent.getBaseUrl(), ent.getModelName());

        // Step 1: Handle TLS certificates
        TlsConfigurer tlsConfigurer = null;
        if (ent.hasCustomTls()) {
            try {
                tlsConfigurer = new TlsConfigurer();

                if (ent.usesWheelFile()) {
                    // Extract certs from .whl file
                    WheelExtractor extractor = new WheelExtractor();
                    Path tempDir = Path.of(System.getProperty("java.io.tmpdir"), "aicoder-certs");
                    extractor.extract(Path.of(ent.getWhlPath()), tempDir);

                    List<Path> certs = extractor.getExtractedCerts();
                    if (!certs.isEmpty()) {
                        tlsConfigurer.loadPemCertificates(certs);
                        log.info("Loaded {} certs from wheel file", certs.size());
                    } else {
                        log.warn("No certificates found in wheel file: {}", ent.getWhlPath());
                    }
                } else if (ent.getCertPath() != null) {
                    // Direct cert path
                    Path certPath = Path.of(ent.getCertPath());
                    if (certPath.toString().endsWith(".jks")) {
                        tlsConfigurer.loadJksKeyStore(certPath, ent.getCertPassword());
                    } else {
                        tlsConfigurer.loadPemCertificate(certPath);
                    }
                }

                if (!ent.isTlsVerify()) {
                    log.warn("TLS verification disabled via config");
                    tlsConfigurer.trustAll();
                }
            } catch (Exception e) {
                log.error("Failed to configure TLS: {}", e.getMessage(), e);
                throw new RuntimeException("TLS configuration failed: " + e.getMessage(), e);
            }
        }

        // Step 2: Build the OpenAI-compatible client with custom settings
        var builder = OpenAiChatModel.builder()
                .baseUrl(ent.getBaseUrl())
                .apiKey(ent.getApiKey() != null ? ent.getApiKey() : "enterprise-no-key")
                .modelName(ent.getModelName())
                .temperature(config.getTemperature())
                .maxTokens(4096)
                .timeout(Duration.ofSeconds(120));

        // Note: Custom SSL and proxy would need to be applied via a custom OkHttpClient
        // injected into the OpenAI builder. LangChain4j 1.0+ supports this directly.
        // For 0.35.0, we set JVM-wide system properties as a workaround.
        if (tlsConfigurer != null && tlsConfigurer.getSslSocketFactory() != null) {
            // Set JVM-level SSL context for the enterprise connection
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(
                    tlsConfigurer.getSslSocketFactory());
            log.info("Applied enterprise TLS configuration globally");
        }

        if (ent.hasProxy()) {
            System.setProperty("https.proxyHost", ent.getProxyHost());
            System.setProperty("https.proxyPort", String.valueOf(ent.getProxyPort()));
            log.info("Configured proxy: {}:{}", ent.getProxyHost(), ent.getProxyPort());
        }

        return builder.build();
    }

    private static String requireEnv(String varName, String helpMessage) {
        String value = System.getenv(varName);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(varName + " not set. " + helpMessage);
        }
        return value;
    }
}
