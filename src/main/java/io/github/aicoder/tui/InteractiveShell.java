package io.github.aicoder.tui;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import io.github.aicoder.agent.AiCoderAgent;
import io.github.aicoder.config.AiCoderConfig;
import io.github.aicoder.config.LlmProviderFactory;
import io.github.aicoder.core.AgentMemory;
import io.github.aicoder.core.CodebaseIngestor;
import io.github.aicoder.tools.BuildTools;
import io.github.aicoder.tools.FileTools;
import io.github.aicoder.tools.GitTools;
import io.github.aicoder.tools.SearchTools;
import io.github.aicoder.tools.AstTools;
import org.jline.reader.*;
import org.jline.reader.impl.DefaultParser;
import org.jline.reader.impl.history.DefaultHistory;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interactive shell for AICoder — Claude Code-like REPL experience.
 *
 * No static mode detection — the LLM itself decides intent from the system
 * prompt.
 * We only provide file scoping hints extracted from the user's input.
 */
public class InteractiveShell {

    private static final Logger log = LoggerFactory.getLogger(InteractiveShell.class);
    private static final Pattern FILE_PATTERN = Pattern.compile(
            "\\b([\\w/.-]+\\.(java|py|js|ts|xml|yml|yaml|json|properties|md|txt|go|rs|kt|scala|html|css|sql))\\b");

    private final Path projectRoot;
    private final String modelProvider;
    private final AiCoderConfig config;

    public InteractiveShell(Path projectRoot, String modelProvider, AiCoderConfig config) {
        this.projectRoot = projectRoot;
        this.modelProvider = config != null ? config.getProvider() : modelProvider;
        this.config = config;
    }

    public void run() {
        try (Terminal terminal = TerminalBuilder.builder()
                .system(true)
                .build()) {

            LineReader reader = LineReaderBuilder.builder()
                    .terminal(terminal)
                    .parser(new DefaultParser())
                    .history(new DefaultHistory())
                    .variable(LineReader.HISTORY_FILE, projectRoot.resolve(".aicoder/history").toString())
                    .build();

            // Print banner
            TerminalRenderer.printBanner();

            // Load memory
            AgentMemory memory = AgentMemory.load(projectRoot);
            if (!memory.toPromptContext().isEmpty()) {
                TerminalRenderer.status(TerminalRenderer.ICON_MEMORY,
                        "Memory loaded (" + memory.getData().recentActions.size() + " past actions)");
            }

            // Show project context
            TerminalRenderer.status("📁",
                    "Project: " + TerminalRenderer.CYAN + projectRoot + TerminalRenderer.RESET);

            // Index codebase
            TerminalRenderer.status(TerminalRenderer.ICON_SEARCH, "Indexing codebase...");

            FileTools fileTools = new FileTools(projectRoot, false);
            BuildTools buildTools = new BuildTools(projectRoot);
            GitTools gitTools = new GitTools(projectRoot);

            // Wire interactive diff approval
            PermissionGate permissionGate = new PermissionGate(true, reader);
            fileTools.setPermissionGate(permissionGate);

            dev.langchain4j.model.embedding.EmbeddingModel embeddingModel = new dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel();
            CodebaseIngestor ingestor = new CodebaseIngestor(projectRoot, embeddingModel);
            SearchTools searchTools = new SearchTools(ingestor);
            AstTools astTools = new AstTools(projectRoot);

            try {
                ingestor.ingest();
                TerminalRenderer.success("Indexed " + ingestor.getTotalChunks() + " code chunks.");
            } catch (IOException e) {
                TerminalRenderer.error("Indexing failed: " + e.getMessage());
            }

            // Create LLM
            TerminalRenderer.status(TerminalRenderer.ICON_AGENT,
                    "Model: " + TerminalRenderer.BOLD + modelProvider + TerminalRenderer.RESET);
            ChatLanguageModel chatModel = LlmProviderFactory.create(modelProvider, config);

            // Create AI Service — the @SystemMessage on AiCoderAgent handles all intent
            // logic
            AiCoderAgent agent = AiServices.builder(AiCoderAgent.class)
                    .chatLanguageModel(chatModel)
                    .chatMemory(MessageWindowChatMemory.withMaxMessages(20))
                    .tools(fileTools, buildTools, gitTools, searchTools, astTools, memory)
                    .build();

            System.out.println();
            TerminalRenderer.status("💬", "Ready! Type your request, or " +
                    TerminalRenderer.DIM + "/help" + TerminalRenderer.RESET +
                    " for commands. " + TerminalRenderer.DIM + "Ctrl+D to exit." + TerminalRenderer.RESET);
            System.out.println();

            // REPL loop — just pass user input + file scope hints, let the LLM decide
            // everything
            String memoryContext = memory.toPromptContext();
            while (true) {
                String input;
                try {
                    input = reader.readLine(TerminalRenderer.prompt());
                } catch (UserInterruptException e) {
                    continue;
                } catch (EndOfFileException e) {
                    break;
                }

                if (input == null || input.isBlank())
                    continue;
                String trimmed = input.trim();

                // Handle slash commands
                if (trimmed.startsWith("/")) {
                    handleCommand(trimmed, memory);
                    continue;
                }

                // Build prompt — NO static mode detection, just user input + scoping hints
                StringBuilder prompt = new StringBuilder();
                prompt.append(trimmed);

                // Extract file references for scoping
                List<String> files = extractFileReferences(trimmed);
                if (!files.isEmpty()) {
                    prompt.append("\n\n[Scope: focus on ").append(String.join(", ", files));
                    prompt.append(". Ask before reading other files.]");
                }

                // Inject memory context
                if (!memoryContext.isEmpty()) {
                    prompt.append("\n\n").append(memoryContext);
                }

                System.out.println();

                // Execute — the LLM reads the @SystemMessage and decides what to do
                try {
                    String response = agent.chat(prompt.toString());

                    System.out.println();
                    TerminalRenderer.section("Agent Response");
                    System.out.println();
                    TerminalRenderer.agentResponse(response);
                    System.out.println();

                    // Save action to memory
                    memory.addAction(trimmed);
                    memory.save();
                    memoryContext = memory.toPromptContext();

                } catch (Exception e) {
                    TerminalRenderer.error("Agent error: " + e.getMessage());
                    log.error("Agent error", e);
                }
            }

            // Save on exit
            memory.save();
            System.out.println();
            TerminalRenderer.success("Session ended. Memory saved. Goodbye!");
            System.out.println();

        } catch (IOException e) {
            System.err.println("Failed to initialize terminal: " + e.getMessage());
        }
    }

    private void handleCommand(String command, AgentMemory memory) {
        switch (command.toLowerCase()) {
            case "/help" -> {
                System.out.println();
                TerminalRenderer.section("Commands");
                System.out.println(
                        "  " + TerminalRenderer.BOLD + "/help" + TerminalRenderer.RESET + "     — Show this help");
                System.out.println(
                        "  " + TerminalRenderer.BOLD + "/memory" + TerminalRenderer.RESET + "   — Show stored memory");
                System.out.println(
                        "  " + TerminalRenderer.BOLD + "/clear" + TerminalRenderer.RESET + "    — Clear screen");
                System.out.println(
                        "  " + TerminalRenderer.BOLD + "/quit" + TerminalRenderer.RESET + "     — Exit AICoder");
                System.out.println();
                System.out.println(
                        "  " + TerminalRenderer.DIM + "Just type naturally! Examples:" + TerminalRenderer.RESET);
                System.out.println("  " + TerminalRenderer.DIM + "  look at AiCoderCLI.java" + TerminalRenderer.RESET);
                System.out.println(
                        "  " + TerminalRenderer.DIM + "  fix the NPE in PaymentService.java" + TerminalRenderer.RESET);
                System.out.println("  " + TerminalRenderer.DIM + "  what do you think about the auth module?"
                        + TerminalRenderer.RESET);
                System.out.println();
            }
            case "/memory" -> {
                System.out.println();
                String ctx = memory.toPromptContext();
                if (ctx.isEmpty()) {
                    TerminalRenderer.status(TerminalRenderer.ICON_MEMORY, "No memory stored yet.");
                } else {
                    TerminalRenderer.agentResponse(ctx);
                }
                System.out.println();
            }
            case "/clear" -> {
                System.out.print("\033[H\033[2J");
                System.out.flush();
            }
            case "/quit", "/exit", "/q" -> {
                memory.save();
                TerminalRenderer.success("Memory saved. Goodbye!");
                System.exit(0);
            }
            default -> TerminalRenderer.error("Unknown command: " + command + ". Type /help for commands.");
        }
    }

    /**
     * Extract file references from user input (e.g., "look at AiCoderCLI.java").
     */
    private List<String> extractFileReferences(String input) {
        List<String> files = new ArrayList<>();
        Matcher matcher = FILE_PATTERN.matcher(input);
        while (matcher.find()) {
            files.add(matcher.group(1));
        }
        return files;
    }
}
