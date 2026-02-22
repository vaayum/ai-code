package io.github.aicoder.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.mcp.McpToolProvider;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.HttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Loads MCP server configurations from .aicoder/mcp.json (or a user-specified
 * path)
 * and produces a combined McpToolProvider that the agent can use alongside
 * built-in tools.
 *
 * <p>Supported config formats match the standard MCP JSON spec used by Claude,
 * VS Code, CGC, etc.
 * <br><b>Array format (native):</b>
 * <pre>{@code
 * {
 * "mcpServers": [
 * { "key": "github", "type": "stdio", "command":
 * ["npx","-y","@modelcontextprotocol/server-github"],
 * "env": { "GITHUB_TOKEN": "ghp_..." } },
 * { "key": "my-api", "type": "http", "url": "http://localhost:3001/mcp" }
 * ]
 * }
 * }</pre>
 * <b>Object-keyed format (Claude/CGC/VS Code standard):</b>
 * <pre>{@code
 * {
 * "mcpServers": {
 * "CodeGraphContext": {
 * "command": "cgc", "args": ["mcp", "start"],
 * "env": { "NEO4J_URI": "bolt://localhost:7687", ... }
 * }
 * }
 * }
 * }</pre>
 */
public class McpServerLoader {

    private static final Logger log = LoggerFactory.getLogger(McpServerLoader.class);
    private static final String DEFAULT_MCP_FILE = ".aicoder/mcp.json";

    private final Path projectRoot;

    public McpServerLoader(Path projectRoot) {
        this.projectRoot = projectRoot;
    }

    // ── Public API ─────────────────────────────────────────────────────────

    /**
     * Auto-discover and load .aicoder/mcp.json from the project root.
     * Returns null if no config file is found.
     */
    public McpToolProvider loadDefault() {
        Path defaultPath = projectRoot.resolve(DEFAULT_MCP_FILE);
        if (!Files.exists(defaultPath)) {
            return null;
        }
        return loadFrom(defaultPath);
    }

    /**
     * Load from an explicit path (from --mcp CLI flag).
     */
    public McpToolProvider loadFrom(Path configPath) {
        if (!Files.exists(configPath)) {
            log.warn("MCP config not found: {}", configPath);
            return null;
        }

        try {
            String json = Files.readString(configPath);
            List<McpServerConfig> configs = parse(json);

            if (configs.isEmpty()) {
                System.out.println("⚠️  mcp.json has no server entries.");
                return null;
            }

            List<McpClient> clients = buildClients(configs);
            if (clients.isEmpty()) {
                return null;
            }

            return McpToolProvider.builder()
                    .mcpClients(clients)
                    .failIfOneServerFails(false) // gracefully skip unreachable servers
                    .build();

        } catch (Exception e) {
            log.error("Failed to load MCP config from {}: {}", configPath, e.getMessage());
            System.err.println("⚠️  Could not load MCP config: " + e.getMessage());
            return null;
        }
    }

    // ── Config Parsing ──────────────────────────────────────────────────────

    /**
     * Parses both array format (our native) and object-keyed format (Claude/CGC/VS
     * Code).
     */
    @SuppressWarnings("unchecked")
    List<McpServerConfig> parse(String json) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> root = mapper.readValue(json, Map.class);
        Object serversNode = root.get("mcpServers");

        if (serversNode == null) {
            return Collections.emptyList();
        }

        List<McpServerConfig> configs = new ArrayList<>();

        if (serversNode instanceof List<?> list) {
            // ── Array format: [{"key":"github","type":"stdio","command":[...]}]
            for (Object item : list) {
                if (item instanceof Map<?, ?>) {
                    configs.add(fromMap((Map<String, Object>) item, null));
                }
            }
        } else if (serversNode instanceof Map<?, ?> objectMap) {
            // ── Object-keyed format (Claude/CGC):
            // {"CodeGraphContext":{"command":"cgc",...}}
            for (Map.Entry<?, ?> entry : objectMap.entrySet()) {
                String key = entry.getKey().toString();
                Map<String, Object> serverMap = (Map<String, Object>) entry.getValue();
                configs.add(fromMap(serverMap, key));
            }
        }

        return configs;
    }

    @SuppressWarnings("unchecked")
    private McpServerConfig fromMap(Map<String, Object> map, String fallbackKey) {
        McpServerConfig cfg = new McpServerConfig();

        cfg.key = map.getOrDefault("key", fallbackKey != null ? fallbackKey : "mcp").toString();

        // type: explicit or inferred from presence of url/command
        if (map.containsKey("type")) {
            cfg.type = map.get("type").toString();
        } else if (map.containsKey("url")) {
            cfg.type = "http";
        } else {
            cfg.type = "stdio";
        }

        // command: string or array
        Object cmd = map.get("command");
        if (cmd instanceof List<?> list) {
            cfg.command = list.stream().map(Object::toString).toList();
        } else if (cmd instanceof String s) {
            cfg.command = new ArrayList<>(List.of(s));
        }

        // args (CGC format uses separate "args" array alongside "command" string)
        Object args = map.get("args");
        if (args instanceof List<?> list) {
            List<String> argList = list.stream().map(Object::toString).toList();
            if (cfg.command != null) {
                // merge: command is the binary, args are its arguments
                List<String> full = new ArrayList<>(cfg.command);
                full.addAll(argList);
                cfg.command = full;
            } else {
                cfg.command = new ArrayList<>(argList);
            }
        }

        cfg.url = map.containsKey("url") ? map.get("url").toString() : null;
        cfg.image = map.containsKey("image") ? map.get("image").toString() : null;
        cfg.env = map.containsKey("env")
                ? ((Map<String, Object>) map.get("env")).entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue())))
                : Map.of();

        return cfg;
    }

    // ── Client Building ─────────────────────────────────────────────────────

    private List<McpClient> buildClients(List<McpServerConfig> configs) {
        List<McpClient> clients = new ArrayList<>();

        System.out.println("🔌 MCP Servers (" + configs.size() + " configured):");
        for (McpServerConfig cfg : configs) {
            try {
                McpTransport transport = buildTransport(cfg);
                // In langchain4j 1.0.0-beta3 the builder is an inner class,
                // constructed via new DefaultMcpClient.Builder()
                McpClient client = new DefaultMcpClient(
                        new DefaultMcpClient.Builder()
                                .transport(transport)
                                .clientName("ai-code/" + cfg.key));
                clients.add(client);
                System.out.printf("   ✓ %-16s [%s]%s%n",
                        cfg.key, cfg.type, describeServer(cfg));
            } catch (Exception e) {
                System.err.printf("   ✗ %-16s [%s] FAILED: %s%n", cfg.key, cfg.type, e.getMessage());
                log.warn("Failed to build MCP client '{}': {}", cfg.key, e.getMessage());
            }
        }
        System.out.println();
        return clients;
    }

    private McpTransport buildTransport(McpServerConfig cfg) {
        return switch (cfg.type.toLowerCase()) {
            case "stdio" -> {
                if (cfg.command == null || cfg.command.isEmpty()) {
                    throw new IllegalArgumentException("stdio transport requires 'command'");
                }
                List<String> resolvedCmd = cfg.command.stream()
                        .map(McpServerLoader::expandEnv)
                        .toList();
                Map<String, String> resolvedEnv = cfg.env.entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, e -> expandEnv(e.getValue())));

                yield new StdioMcpTransport(
                        new StdioMcpTransport.Builder()
                                .command(resolvedCmd)
                                .environment(resolvedEnv)
                                .logEvents(log.isDebugEnabled()));
            }
            case "http", "sse" -> {
                if (cfg.url == null) {
                    throw new IllegalArgumentException("http transport requires 'url'");
                }
                yield new HttpMcpTransport(
                        new HttpMcpTransport.Builder()
                                .sseUrl(expandEnv(cfg.url))
                                .logRequests(log.isDebugEnabled())
                                .logResponses(log.isDebugEnabled()));
            }
            default -> throw new IllegalArgumentException(
                    "Unknown MCP transport type: '" + cfg.type
                            + "'. Supported: stdio, http");
        };
    }

    private static final Pattern ENV_VAR_PATTERN = Pattern.compile("\\$\\{([^}]+)}");

    /** Expand ${ENV_VAR} patterns in strings using the runtime environment. */
    private static String expandEnv(String value) {
        if (value == null)
            return null;
        Matcher m = ENV_VAR_PATTERN.matcher(value);
        return m.replaceAll(matchResult -> {
            String envVal = System.getenv(matchResult.group(1));
            return envVal != null ? Matcher.quoteReplacement(envVal) : Matcher.quoteReplacement(matchResult.group(0));
        });
    }

    private static String describeServer(McpServerConfig cfg) {
        if (cfg.command != null && !cfg.command.isEmpty()) {
            return " → " + String.join(" ", cfg.command);
        }
        if (cfg.url != null)
            return " → " + cfg.url;
        if (cfg.image != null)
            return " → docker:" + cfg.image;
        return "";
    }

    // ── Config Data Class ────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    static class McpServerConfig {
        String key;
        String type; // stdio | http
        List<String> command; // for stdio
        String url; // for http
        String image; // reserved for docker (future)
        Map<String, String> env = Map.of();
    }
}
