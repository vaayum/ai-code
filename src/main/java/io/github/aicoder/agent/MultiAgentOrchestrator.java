package io.github.aicoder.agent;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.service.AiServices;
import io.github.aicoder.agent.multi.AgentRole;
import io.github.aicoder.agent.multi.CoderAgent;
import io.github.aicoder.agent.multi.PlannerAgent;
import io.github.aicoder.agent.multi.ReviewerAgent;
import io.github.aicoder.agent.multi.TesterAgent;
import io.github.aicoder.agent.multi.WorkItem;
import io.github.aicoder.config.AiCoderConfig;
import io.github.aicoder.config.LlmProviderFactory;
import io.github.aicoder.core.AgentMemory;
import io.github.aicoder.core.CodebaseIngestor;
import io.github.aicoder.tools.AstTools;
import io.github.aicoder.tools.BuildTools;
import io.github.aicoder.tools.FileTools;
import io.github.aicoder.tools.GitTools;
import io.github.aicoder.tools.SearchTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Orchestrates a team of specialized sub-agents to handle complex coding tasks.
 *
 * <p>
 * Execution flow:
 * <ol>
 * <li>PlannerAgent decomposes the user task into a JSON work plan</li>
 * <li>Work items are dispatched to CoderAgent, ReviewerAgent, TesterAgent in
 * parallel</li>
 * <li>Each sub-agent runs on a Java virtual thread with its own LLM
 * connection</li>
 * <li>PlannerAgent synthesizes the sub-agent results into a final summary</li>
 * </ol>
 *
 * <p>
 * This class is a drop-in companion to {@link AgentOrchestrator}. The
 * single-agent path
 * is entirely unchanged.
 */
public class MultiAgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(MultiAgentOrchestrator.class);

    private final Path projectRoot;
    private final String modelProvider;
    private final AiCoderConfig config;
    private final boolean dryRun;
    private final int maxParallel;

    // Shared tool instances (thread-safe: tools use synchronized I/O or stateless
    // ops)
    private final FileTools fileTools;
    private final BuildTools buildTools;
    private final GitTools gitTools;
    private final SearchTools searchTools;
    private final AstTools astTools;

    public MultiAgentOrchestrator(Path projectRoot, String modelProvider,
            AiCoderConfig config, boolean dryRun, int maxParallel) {
        this.projectRoot = projectRoot;
        this.modelProvider = config != null ? config.getProvider() : modelProvider;
        this.config = config;
        this.dryRun = dryRun;
        this.maxParallel = maxParallel;

        this.fileTools = new FileTools(projectRoot, dryRun);
        this.buildTools = new BuildTools(projectRoot);
        this.gitTools = new GitTools(projectRoot);

        dev.langchain4j.model.embedding.EmbeddingModel embeddingModel = new dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel();
        CodebaseIngestor ingestor = new CodebaseIngestor(projectRoot, embeddingModel);
        this.searchTools = new SearchTools(ingestor);
        this.astTools = new AstTools(projectRoot);
    }

    /**
     * Execute a task using multi-agent collaboration.
     *
     * @param instruction the natural-language task from the user
     */
    public void execute(String instruction) {
        printBanner();
        log.info("=== Multi-Agent Mode ===");
        log.info("Task: {}", instruction);

        // Load shared agent memory
        AgentMemory memory = AgentMemory.load(projectRoot);

        // ── Step 1: Planner decomposes the task ──────────────────────────────
        System.out.println("🧠 Planner analyzing task...\n");
        PlannerAgent planner = buildPlanner(memory);
        String workPlanJson;
        try {
            workPlanJson = planner.decompose(instruction);
            System.out.println("📋 Work plan from Planner:\n" + workPlanJson + "\n");
        } catch (Exception e) {
            System.err.println("❌ Planner failed to decompose task: " + e.getMessage());
            log.error("Planner error", e);
            return;
        }

        // ── Step 2: Parse work plan into WorkItems ───────────────────────────
        List<WorkItem> workItems = parseWorkPlan(workPlanJson);
        if (workItems.isEmpty()) {
            System.out.println("⚠️  Planner produced no work items. Nothing to execute.");
            return;
        }

        System.out.printf("🧠 Planner decomposed task into %d work item(s)%n%n", workItems.size());

        // ── Step 3: Dispatch sub-agents in parallel on virtual threads ────────
        List<String> agentResults = dispatchInParallel(workItems, memory);

        // ── Step 4: Planner synthesizes results ───────────────────────────────
        System.out.println("\n🧠 Planner synthesizing results...\n");
        String synthesis = "(No sub-agent results to synthesize)";
        if (!agentResults.isEmpty()) {
            String joinedResults = String.join("\n\n---\n\n", agentResults);
            try {
                synthesis = planner.synthesize(instruction, joinedResults);
            } catch (Exception e) {
                log.error("Planner synthesis error", e);
                synthesis = "Synthesis failed: " + e.getMessage()
                        + "\n\n--- Raw results ---\n" + joinedResults;
            }
        }

        // ── Step 5: Print final summary ────────────────────────────────────────
        System.out.println("\n" + "═".repeat(60));
        System.out.println("✅  Multi-Agent Task Complete");
        System.out.println("═".repeat(60));
        System.out.println(synthesis);

        // Persist memory action
        memory.addAction("MULTI-AGENT: " + instruction);
        memory.save();
    }

    // ── Construction helpers ──────────────────────────────────────────────────

    private PlannerAgent buildPlanner(AgentMemory memory) {
        ChatLanguageModel model = LlmProviderFactory.create(modelProvider, config);
        return AiServices.builder(PlannerAgent.class)
                .chatLanguageModel(model)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(10))
                .tools(memory)
                .build();
    }

    private CoderAgent buildCoder(AgentMemory memory) {
        ChatLanguageModel model = LlmProviderFactory.create(modelProvider, config);
        return AiServices.builder(CoderAgent.class)
                .chatLanguageModel(model)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(15))
                .tools(fileTools, astTools, gitTools, searchTools, memory)
                .build();
    }

    private ReviewerAgent buildReviewer(AgentMemory memory) {
        ChatLanguageModel model = LlmProviderFactory.create(modelProvider, config);
        return AiServices.builder(ReviewerAgent.class)
                .chatLanguageModel(model)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(10))
                .tools(fileTools, searchTools, gitTools, memory)
                .build();
    }

    private TesterAgent buildTester(AgentMemory memory) {
        ChatLanguageModel model = LlmProviderFactory.create(modelProvider, config);
        return AiServices.builder(TesterAgent.class)
                .chatLanguageModel(model)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(10))
                .tools(buildTools, fileTools, memory)
                .build();
    }

    /**
     * Parses the Planner's JSON response into a list of {@link WorkItem}s.
     * Uses simple regex extraction keyed on the three known role names.
     * Gracefully handles malformed JSON or markdown fences.
     */
    private List<WorkItem> parseWorkPlan(String rawJson) {
        List<WorkItem> items = new ArrayList<>();
        // Strip possible markdown code fences the LLM may have added
        String json = rawJson.trim()
                .replaceAll("(?s)^```(?:json)?\\s*", "")
                .replaceAll("(?s)\\s*```$", "")
                .trim();
        try {
            extractJsonField(json, "coder").ifPresent(
                    v -> items.add(new WorkItem(AgentRole.CODER, v)));
            extractJsonField(json, "reviewer").ifPresent(
                    v -> items.add(new WorkItem(AgentRole.REVIEWER, v)));
            extractJsonField(json, "tester").ifPresent(
                    v -> items.add(new WorkItem(AgentRole.TESTER, v)));
        } catch (Exception e) {
            log.warn("Could not parse Planner JSON: {}. Falling back to single coder task.", e.getMessage());
            items.add(new WorkItem(AgentRole.CODER, rawJson));
        }
        if (items.isEmpty()) {
            // Non-JSON response from Planner — treat the whole text as a coder task
            log.warn("No recognized keys in work plan. Treating as plain coder task.");
            items.add(new WorkItem(AgentRole.CODER, rawJson));
        }
        return items;
    }

    /**
     * Extracts a JSON string value for a given key using regex.
     * Handles escaped characters and null values.
     */
    private java.util.Optional<String> extractJsonField(String json, String key) {
        // Matches: "key": "value" (with escaped quotes inside value)
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(
                "\"" + key + "\"\\s*:\\s*\"((?:[^\\\\\"]|\\\\.)*)\"");
        java.util.regex.Matcher m = p.matcher(json);
        if (m.find()) {
            String value = m.group(1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
            return value.isBlank() ? java.util.Optional.empty() : java.util.Optional.of(value);
        }
        return java.util.Optional.empty();
    }

    // ── Parallel dispatch ──────────────────────────────────────────────────────

    /**
     * Dispatches each work item to its sub-agent on a virtual thread and collects
     * results.
     */
    private List<String> dispatchInParallel(List<WorkItem> workItems, AgentMemory memory) {
        int poolSize = Math.min(workItems.size(), maxParallel);
        // Fixed thread pool — sub-agents run concurrently on platform threads (Java 17
        // compatible)
        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        List<String> results = new ArrayList<>();

        try {
            List<Future<String>> futures = new ArrayList<>();

            for (WorkItem item : workItems) {
                System.out.printf("  → Dispatching %s%n", item.role().label());
                Callable<String> task = createAgentTask(item, memory);
                futures.add(executor.submit(task));
            }

            // Collect results in submission order
            for (int i = 0; i < futures.size(); i++) {
                WorkItem item = workItems.get(i);
                try {
                    System.out.printf("%n%s Starting...%n", item.role().label());
                    String result = futures.get(i).get(); // blocks until this agent finishes
                    String labeled = item.role().label() + " Result:\n" + result;
                    results.add(labeled);
                    System.out.printf("%s Done.%n", item.role().label());
                } catch (Exception e) {
                    log.error("{} agent error", item.role(), e);
                    results.add(item.role().label() + " FAILED: " + e.getMessage());
                    System.err.printf("❌ %s failed: %s%n", item.role().label(), e.getMessage());
                }
            }
        } finally {
            executor.shutdown();
        }

        return results;
    }

    /**
     * Creates a {@link Callable} that builds and runs the appropriate sub-agent for
     * a work item.
     */
    private Callable<String> createAgentTask(WorkItem item, AgentMemory memory) {
        return switch (item.role()) {
            case CODER -> () -> buildCoder(memory).execute(item.instruction());
            case REVIEWER -> () -> buildReviewer(memory).review(item.instruction());
            case TESTER -> () -> buildTester(memory).test(item.instruction());
        };
    }

    // ── UI helpers ──────────────────────────────────────────────────────────────

    private void printBanner() {
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║       Multi-Agent Mode Activated  🤖🤖🤖  ║");
        System.out.println("╠══════════════════════════════════════════╣");
        System.out.printf("║  Agents:    Planner + Coder + Reviewer + Tester  %n");
        System.out.printf("║  Parallel:  %d max concurrent sub-agents%n", maxParallel);
        System.out.printf("║  Model:     %-28s║%n", modelProvider);
        System.out.printf("║  Target:    %-28s║%n", truncate(projectRoot.toString(), 28));
        System.out.println("╚══════════════════════════════════════════╝");
        System.out.println();
    }

    private static String truncate(String s, int maxLen) {
        if (s.length() <= maxLen)
            return s;
        return "..." + s.substring(s.length() - maxLen + 3);
    }
}
