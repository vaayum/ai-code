package io.github.aicoder.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Parsed .ai-code.yml configuration.
 * Supports both open (cloud BYOK) and enterprise (on-premise) modes.
 *
 * Note: Uses a lightweight manual YAML parser to avoid adding
 * a heavy SnakeYAML dependency for simple key-value config.
 */
public class AiCoderConfig {

    private static final Logger log = LoggerFactory.getLogger(AiCoderConfig.class);

    private String mode = "open"; // "open" or "enterprise"
    private String provider = "openai"; // openai, anthropic, ollama, enterprise
    private String model = "gpt-4o";

    // Agent settings
    private int maxRetries = 3;
    private double temperature = 0.1;

    // Build settings
    private String buildCommand = "mvn";
    private String buildArgs = "clean compile";

    // Enterprise settings
    private EnterpriseConfig enterprise;

    public static AiCoderConfig load(Path configPath) throws IOException {
        if (!Files.exists(configPath)) {
            log.warn("Config file not found: {}, using defaults", configPath);
            return new AiCoderConfig();
        }

        String content = Files.readString(configPath);
        AiCoderConfig config = new AiCoderConfig();
        Map<String, String> flatMap = parseSimpleYaml(content);

        config.mode = flatMap.getOrDefault("mode", "open");
        config.provider = flatMap.getOrDefault("provider", "openai");
        config.model = flatMap.getOrDefault("model", "gpt-4o");
        config.maxRetries = Integer.parseInt(flatMap.getOrDefault("agent.maxRetries", "3"));
        config.temperature = Double.parseDouble(flatMap.getOrDefault("agent.temperature", "0.1"));
        config.buildCommand = flatMap.getOrDefault("build.command", "mvn");
        config.buildArgs = flatMap.getOrDefault("build.args", "clean compile");

        // Parse enterprise block if mode is enterprise
        if ("enterprise".equals(config.mode)) {
            config.provider = "enterprise";
            EnterpriseConfig ent = new EnterpriseConfig();
            ent.setBaseUrl(resolveEnvVars(flatMap.getOrDefault("enterprise.baseUrl", "")));
            ent.setModelName(flatMap.getOrDefault("enterprise.model", ""));
            ent.setApiKey(resolveEnvVars(flatMap.getOrDefault("enterprise.apiKey", "")));
            ent.setWhlPath(flatMap.getOrDefault("enterprise.whlPath", null));
            ent.setCertPath(flatMap.getOrDefault("enterprise.certPath", null));
            ent.setCertPassword(flatMap.getOrDefault("enterprise.certPassword", null));
            ent.setProxyHost(flatMap.getOrDefault("enterprise.proxy.host", null));
            ent.setTlsVerify(!"false".equals(flatMap.getOrDefault("enterprise.tlsVerify", "true")));

            String proxyPort = flatMap.getOrDefault("enterprise.proxy.port", "0");
            ent.setProxyPort(Integer.parseInt(proxyPort));

            config.enterprise = ent;
            log.info("Enterprise mode configured: baseUrl={}, model={}", ent.getBaseUrl(), ent.getModelName());
        }

        log.info("Config loaded: mode={}, provider={}, model={}", config.mode, config.provider, config.model);
        return config;
    }

    /**
     * Resolves ${ENV_VAR} references in config values.
     */
    private static String resolveEnvVars(String value) {
        if (value == null)
            return null;
        if (value.startsWith("${") && value.endsWith("}")) {
            String envVar = value.substring(2, value.length() - 1);
            String envValue = System.getenv(envVar);
            if (envValue != null)
                return envValue;
            log.warn("Environment variable not found: {}", envVar);
        }
        return value;
    }

    /**
     * Lightweight YAML-like parser for flat key-value structures.
     * Handles indentation-based nesting by flattening to dot-separated keys.
     */
    private static Map<String, String> parseSimpleYaml(String content) {
        Map<String, String> result = new HashMap<>();
        String[] lines = content.split("\n");
        String[] prefixStack = new String[10];
        int[] indentStack = new int[10];
        int stackIdx = 0;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#"))
                continue;

            int indent = 0;
            for (char c : line.toCharArray()) {
                if (c == ' ')
                    indent++;
                else
                    break;
            }

            // Pop stack for lines with less indentation
            while (stackIdx > 0 && indent <= indentStack[stackIdx - 1]) {
                stackIdx--;
            }

            if (trimmed.contains(":")) {
                int colonIdx = trimmed.indexOf(":");
                String key = trimmed.substring(0, colonIdx).trim();
                String value = trimmed.substring(colonIdx + 1).trim();

                // Build full key path
                StringBuilder fullKey = new StringBuilder();
                for (int i = 0; i < stackIdx; i++) {
                    fullKey.append(prefixStack[i]).append(".");
                }
                fullKey.append(key);

                if (value.isEmpty()) {
                    // This is a parent key, push onto stack
                    if (stackIdx < prefixStack.length) {
                        prefixStack[stackIdx] = key;
                        indentStack[stackIdx] = indent;
                        stackIdx++;
                    }
                } else {
                    // Strip surrounding quotes
                    if ((value.startsWith("\"") && value.endsWith("\""))
                            || (value.startsWith("'") && value.endsWith("'"))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    // Strip array notation [item1, item2] → "item1 item2"
                    if (value.startsWith("[") && value.endsWith("]")) {
                        value = value.substring(1, value.length() - 1)
                                .replaceAll(",\\s*", " ").trim();
                    }
                    result.put(fullKey.toString(), value);
                }
            }
        }
        return result;
    }

    // --- Getters ---
    public String getMode() {
        return mode;
    }

    public String getProvider() {
        return provider;
    }

    public String getModel() {
        return model;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public double getTemperature() {
        return temperature;
    }

    public String getBuildCommand() {
        return buildCommand;
    }

    public String getBuildArgs() {
        return buildArgs;
    }

    public EnterpriseConfig getEnterprise() {
        return enterprise;
    }
}
