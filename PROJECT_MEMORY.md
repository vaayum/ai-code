# AICoder — Project Memory 🧠

> **Living document** — updated every session. Antigravity reads this to resume context.
> **Last updated**: 2026-02-20T18:13:00+05:30

---

## Project Identity

| Key | Value |
|-----|-------|
| **Name** | AICoder |
| **Repo** | [github.com/vaayum/ai-code](https://github.com/vaayum/ai-code) |
| **Local path** | `/Users/nitinmudgal/.gemini/antigravity/scratch/ai-code` |
| **Language** | Java 17 |
| **Build** | Maven (`mvn clean package -DskipTests`) |
| **Run** | `java -jar target/aicoder-1.0-SNAPSHOT.jar -m deepseek` |
| **LLM** | DeepSeek (`deepseek-chat`) via LangChain4j 0.35.0 |
| **API Key env** | `DEEPSEEK_API_KEY` |
| **GitHub user** | vaayum |

---

## Current State

**Status**: Phase 8 complete. Project is functional and pushed to GitHub.

**What works**:
- Interactive REPL mode (Claude Code-like TUI)
- Batch mode for CI/automation
- LLM-based intent detection (no static keywords)
- File scoping with ask-before-explore behavior
- RAG-powered semantic codebase search (local ONNX embeddings)
- Cross-session memory persistence
- 5 LLM provider support (openai/anthropic/deepseek/ollama/enterprise)
- Enterprise TLS/proxy support
- Git-aware tools (branch, commit, diff)
- 21/21 tests passing

**What's pending**:
- [ ] Phase 7: Diagram-to-Code (multimodal vision model integration)
- [ ] Performance optimization for large codebases
- [ ] Streaming token output in interactive mode
- [ ] Better error recovery and retry logic

---

## Completed Phases

### Phase 1: Project Foundation ✅
- Maven project, picocli CLI, LangChain4j, JGit

### Phase 2: Enterprise Configuration ✅
- `LlmProviderFactory` (5 providers), YAML config, TLS/proxy, `.whl` cert extraction

### Phase 3: Agent Tools & RAG ✅
- `FileTools`, `BuildTools`, `GitTools`, `SearchTools`
- `CodebaseIngestor` with JavaParser + AllMiniLmL6V2 embeddings
- ReAct pattern agent loop

### Phase 4: Manual File Selection ✅
- `--files` flag, `--since` for git-diff audits, auto merge-base detection

### Phase 5: Agent Memory ✅
- `.aicoder/memory.json`, cross-session context, `recallMemory`/`saveMemoryEntry` tools

### Phase 6: Interactive TUI ✅
- JLine3 REPL, `TerminalRenderer`, `PermissionGate`, `/help` `/memory` `/clear` commands
- Dual mode: no-args → interactive, with-args → batch

### Phase 7: LLM-Based Intent Detection ✅
- Removed static `detectMode()` keyword matching
- LLM decides intent from system prompt rules (understand → read-only, change → branch+modify)

### Phase 8: File Scoping & Ask-Before-Explore ✅
- Regex extracts file references from user input
- Scope hints injected into prompt
- Agent asks user before reading related files
- No branches in audit/analysis mode

---

## Key Files

| File | Purpose | Lines |
|------|---------|-------|
| `AiCoderCLI.java` | CLI entry point — interactive or batch | ~127 |
| `AiCoderAgent.java` | `@SystemMessage` with intent-based rules | ~60 |
| `AgentOrchestrator.java` | Priority resolver + retry loop | ~200 |
| `InteractiveShell.java` | Claude Code-like REPL | ~250 |
| `TerminalRenderer.java` | Rich ANSI terminal output | ~178 |
| `PermissionGate.java` | y/n/all approval prompts | ~82 |
| `LlmProviderFactory.java` | 5-provider LLM factory | ~150 |
| `AgentMemory.java` | JSON memory persistence + LLM tools | ~200 |
| `CodebaseIngestor.java` | JavaParser → embeddings | ~200 |
| `FileTools.java` | File read/create/update tools | ~150 |
| `GitTools.java` | Git branch/commit/diff tools | ~200 |

---

## Key Design Decisions (for context)

1. **LLM decides intent, not keywords** — system prompt has "understand vs change" rules
2. **Ask-before-explore** — agent reads only requested files, then asks permission for related files
3. **Fat JAR** — single `java -jar` deployment, no setup needed
4. **Local embeddings (ONNX)** — no API calls for search, works offline
5. **Memory persists in JSON** — `.aicoder/memory.json` in project root
6. **No `.jar` in git** — `.gitignore` excludes `target/`

---

## Environment Notes

- **OS**: macOS
- **Java**: 17
- **Maven**: installed via system
- **Git remote**: `https://github.com/vaayum/ai-code.git`
- **Branch**: `main` (clean history, old branches with jars were pruned)

---

## Session Log

| Date | What was done |
|------|---------------|
| 2026-02-20 | Phases 1-8 complete. Interactive TUI, LLM intent detection, file scoping, ask-before-explore. Renamed x-ray → ai-code. Pushed to GitHub. |

---

*This file is read by Antigravity at the start of each session to resume context.*
