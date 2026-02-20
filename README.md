# AI-Code: Autonomous Headless Coding Agent

AI-Code is an autonomous coding agent that helps developers by reading, analyzing, and modifying codebases based on natural language requests. It operates in both interactive and batch modes, supporting various LLM providers including OpenAI, Anthropic, DeepSeek, Ollama, and enterprise on-premise solutions.

## Features

- **Autonomous Code Modification**: Reads, analyzes, and modifies codebases based on natural language instructions
- **Multiple Modes**: `fix`, `refactor`, `audit`, and `test` modes for different coding tasks
- **Interactive Shell**: Real-time conversation with the agent for iterative development
- **Batch Mode**: Headless operation for CI/CD pipelines and automation
- **Multi-LLM Support**: OpenAI, Anthropic, DeepSeek, Ollama, and enterprise providers
- **Enterprise Ready**: On-premise deployment with custom certificates and proxies
- **Git Integration**: Automatic branching, committing, and diff analysis
- **Build Verification**: Compiles and tests changes before committing
- **Memory System**: Remembers project context across sessions

## Installation

### Prerequisites
- Java 17 or higher
- Maven 3.6+
- Git

### Build from Source
```bash
git clone https://github.com/yourusername/ai-code.git
cd ai-code
mvn clean package
```

The built JAR will be at `target/ai-code-1.0-SNAPSHOT.jar`.

### Quick Start
```bash
# Interactive mode
java -jar target/ai-code-1.0-SNAPSHOT.jar

# Batch mode - fix a bug
java -jar target/ai-code-1.0-SNAPSHOT.jar fix "Fix the null pointer exception in UserService"

# Batch mode - refactor code
java -jar target/ai-code-1.0-SNAPSHOT.jar refactor "Extract the validation logic into a separate class"

# Batch mode - audit changes
java -jar target/ai-code-1.0-SNAPSHOT.jar audit --since main "Review security implications"
```

## Configuration

### Environment Variables
Set your LLM API keys as environment variables:
```bash
export OPENAI_API_KEY=sk-...
export ANTHROPIC_API_KEY=sk-ant-...
export DEEPSEEK_API_KEY=sk-...
```

### Configuration File
Create `.ai-code.yml` in your project root:

```yaml
mode: open  # or "enterprise"
provider: openai  # openai, anthropic, deepseek, ollama, enterprise
model: gpt-4o

agent:
  maxRetries: 3
  temperature: 0.1

build:
  command: mvn
  args: clean compile

# Enterprise mode (on-premise)
enterprise:
  baseUrl: https://your-llm.company.com/v1
  model: your-enterprise-model
  apiKey: ${ENTERPRISE_API_KEY}
  tlsVerify: true
  certPath: /path/to/cert.p12
  certPassword: ${CERT_PASSWORD}
  proxy:
    host: proxy.company.com
    port: 8080
```

## Usage Examples

### Interactive Mode
```bash
java -jar ai-code.jar
```
This launches an interactive shell where you can have a conversation with the agent.

### Fix Mode
```bash
java -jar ai-code.jar fix "Fix the SQL injection vulnerability in the login query"
```

### Refactor Mode
```bash
java -jar ai-code.jar refactor "Convert all for-loops to streams in the DataProcessor class"
```

### Audit Mode
```bash
# Audit all changes since main branch
java -jar ai-code.jar audit --since main "Check for security issues"

# Audit specific files
java -jar ai-code.jar audit --files "src/main/java/com/app/Service.java,src/main/java/com/app/Controller.java" "Review code quality"
```

### Test Mode
```bash
java -jar ai-code.jar test "Add unit tests for the PaymentService class"
```

## Command Line Options

```
Usage: ai-code [COMMAND] [INSTRUCTION] [OPTIONS]

Commands:
  fix        Fix bugs or implement features
  refactor   Improve code structure without changing behavior
  audit      Review code for issues
  test       Write or improve tests

Options:
  -d, --dir <directory>      Target project directory (default: current)
  -m, --model <provider>     LLM provider: openai, anthropic, deepseek, ollama, or enterprise
  --config <path>            Path to .ai-code.yml config file
  --max-retries <number>     Max build retry attempts (default: 3)
  --dry-run                  Preview changes without writing to disk
  --since <ref>              Diff-based audit: compare against branch/commit
  --files <file1,file2,...>  Comma-separated list of files to audit

Examples:
  ai-code fix "Fix null pointer in UserService"
  ai-code refactor "Extract validation logic" --dir ../other-project
  ai-code audit --since main "Check security"
  ai-code                    # Interactive mode
```

## Architecture

### Core Components
- **AiCoderCLI**: Command-line interface with Picocli
- **AgentOrchestrator**: Coordinates agent execution and build verification
- **AiCoderAgent**: Main agent logic with LangChain4J integration
- **CodebaseIngestor**: Analyzes and indexes project structure
- **AgentMemory**: Persistent memory for project context
- **InteractiveShell**: TUI for interactive conversations

### Tool System
The agent has access to a comprehensive set of tools:
- `readFile`: Read file contents with line numbers
- `updateFile`: Replace code blocks (requires exact match)
- `createFile`: Create new files
- `listFiles`: List directory contents
- `searchCodebase`: Semantic search across codebase
- `compileProject`: Verify changes compile
- `runTests`: Execute test suite
- `gitTools`: Branching, committing, diff analysis

## Development

### Project Structure
```
src/main/java/io/github/aicoder/
├── AiCoderCLI.java              # CLI entry point
├── agent/
│   ├── AgentOrchestrator.java   # Execution coordinator
│   └── AiCoderAgent.java        # Main agent logic
├── config/                      # Configuration management
├── core/                        # Core functionality
├── tools/                       # File, build, git tools
└── tui/                         # Interactive terminal UI
```

### Building and Testing
```bash
# Compile
mvn compile

# Run tests
mvn test

# Create executable JAR
mvn package

# Run integration tests
mvn verify
```

## Enterprise Deployment

### On-Premise Setup
1. Configure `.ai-code.yml` with enterprise settings
2. Set up TLS certificates if using custom CA
3. Configure proxy settings if behind corporate firewall
4. Set environment variables for sensitive data

### Security Considerations
- API keys should be stored in environment variables, not in config files
- Use `.ai-code.yml` for non-sensitive configuration only
- Enable TLS verification for production deployments
- Consider using enterprise proxy for network isolation

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests for new functionality
5. Submit a pull request

## License

MIT License - see LICENSE file for details.

## Support

- Issues: GitHub Issues
- Documentation: This README and inline code comments
- Community: GitHub Discussions

---

**Note**: AI-Code is designed to assist developers but should be used with caution. Always review AI-generated code before deploying to production.