package dev.localllm.harness.infrastructure.config;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.service.AgentParallelLimit;
import dev.localllm.harness.application.service.RunSubAgentService;

/**
 * Provider-neutral harness settings bound from {@code harness.*}; the Ollama settings of the same
 * prefix are bound by {@code OllamaProperties}.
 *
 * @param provider id of the LLM provider the CLI starts with, case ignored
 * @param model model tag the CLI starts with when the start provider is Ollama
 * @param home directory for sessions, history, logs and user configuration
 * @param thinking thinking mode defaults
 * @param context context window and compaction rules
 * @param agent limits of the agent loop
 * @param tools settings of the built-in tools
 * @param mcp settings of the MCP servers
 * @param instructions limits of the {@code INIT.md} rules
 * @param memory long-term memory switch and limit
 * @param skills limit of the skills list
 * @param knowledge knowledge base switch and limits
 * @param secrets where the master key of the API keys is kept
 */
@ConfigurationProperties("harness")
@Validated
public record HarnessProperties(
    @NotBlank @Pattern(regexp = "(?i)[a-z0-9][a-z0-9-]{0,31}") String provider,
    @NotBlank String model,
    @NotNull Path home,
    @NotNull @Valid Thinking thinking,
    @NotNull @Valid Context context,
    @NotNull @Valid Agent agent,
    @NotNull @Valid Tools tools,
    @DefaultValue @NotNull @Valid Mcp mcp,
    @DefaultValue @NotNull @Valid Instructions instructions,
    @DefaultValue @NotNull @Valid Memory memory,
    @DefaultValue @NotNull @Valid Skills skills,
    @DefaultValue @NotNull @Valid Knowledge knowledge,
    @DefaultValue @NotNull @Valid Secrets secrets) {

  /**
   * Provider the CLI starts with.
   *
   * @return provider id, such as {@code ollama}
   */
  public ProviderId startProvider() {
    return ProviderId.of(provider);
  }

  /**
   * Directory of the JSONL session files.
   *
   * @return sessions directory
   */
  public Path sessionsDirectory() {
    return home.resolve("sessions");
  }

  /**
   * File with the stdio MCP servers in the Claude Desktop format.
   *
   * @return path of {@code mcp.json}
   */
  public Path mcpServersFile() {
    return home.resolve("mcp.json");
  }

  /**
   * Rules file that applies to every session and chat.
   *
   * @return path of the global {@code INIT.md}
   */
  public Path globalInstructionsFile() {
    return home.resolve("INIT.md");
  }

  /**
   * Directory the desktop client starts chats in; it is not a project.
   *
   * @return chats directory
   */
  public Path chatsDirectory() {
    return home.resolve("chats");
  }

  /**
   * Directory of the global skills, one folder with a {@code SKILL.md} per skill.
   *
   * @return skills directory
   */
  public Path skillsDirectory() {
    return home.resolve("skills");
  }

  /**
   * Directory of the global workflows, one YAML file per workflow.
   *
   * @return workflows directory
   */
  public Path workflowsDirectory() {
    return home.resolve("workflows");
  }

  /**
   * Directory of the global agents, one markdown file per agent.
   *
   * @return agents directory
   */
  public Path agentsDirectory() {
    return home.resolve("agents");
  }

  /**
   * Directory of the workflow runs, one folder per run.
   *
   * @return runs directory
   */
  public Path workflowRunsDirectory() {
    return home.resolve("workflow-runs");
  }

  /**
   * File of the long-term memory shared by every session.
   *
   * @return path of {@code memory.jsonl}
   */
  public Path memoryFile() {
    return home.resolve("memory.jsonl");
  }

  /**
   * Directory of the knowledge collections, one folder per collection.
   *
   * @return knowledge directory
   */
  public Path knowledgeDirectory() {
    return home.resolve("knowledge");
  }

  /**
   * File of the providers the user added, without their keys.
   *
   * @return path of {@code providers.json}
   */
  public Path providersFile() {
    return home.resolve("providers.json");
  }

  /**
   * File of the encrypted API keys.
   *
   * @return path of {@code vault.json}
   */
  public Path vaultFile() {
    return home.resolve("vault.json");
  }

  /**
   * File of the master key when no system key store is used.
   *
   * @return path of {@code vault.key}
   */
  public Path vaultKeyFile() {
    return home.resolve("vault.key");
  }

  /**
   * Thinking mode defaults.
   *
   * @param enabled whether thinking is requested from models that support it
   * @param display how reasoning is shown in the terminal
   * @param persist whether reasoning is written to the session file for debugging
   */
  public record Thinking(boolean enabled, @NotNull ThinkingDisplay display, boolean persist) {
  }

  /**
   * Context window and compaction rules.
   *
   * @param compactThreshold share of the window that triggers automatic compaction
   * @param keepTailShare share of the window the most recent messages may take and still be
   *     kept verbatim by a compaction
   * @param charsPerToken average characters per token used for estimates
   */
  public record Context(
      @DecimalMin("0.1") @DecimalMax("0.95") double compactThreshold,
      @DecimalMin("0.0") @DecimalMax("0.5") double keepTailShare,
      @DecimalMin("1.0") double charsPerToken) {
  }

  /**
   * Limits of the agent loop.
   *
   * @param maxIterations model requests allowed in one agent turn
   * @param maxParseFailures consecutive steps with only unknown tool calls before the loop stops
   * @param maxParallel agents of one turn that may work at a time
   * @param maxDepth levels of agents below the chat or a workflow, 1 if agents call no agents
   * @param autostart whether agents the model chose start without a question in new sessions
   */
  public record Agent(
      @Min(1) int maxIterations, @Min(1) int maxParseFailures,
      @DefaultValue("4") @Min(1) @Max(AgentParallelLimit.MAX) int maxParallel,
      @DefaultValue("3") @Min(1) @Max(RunSubAgentService.MAX_DEPTH) int maxDepth,
      boolean autostart) {
  }

  /**
   * Settings of the built-in tools.
   *
   * @param maxOutputChars tool output sent back to the model is cut to this many characters
   * @param shell shell that runs {@code run_command} with {@code -c}
   * @param commandTimeout default timeout of {@code run_command}
   * @param httpTimeout connect and read timeout of {@code http_fetch}
   */
  public record Tools(
      @Min(256) int maxOutputChars,
      @NotBlank String shell,
      @NotNull Duration commandTimeout,
      @NotNull Duration httpTimeout) {
  }

  /**
   * Settings of the MCP servers.
   *
   * @param headers HTTP headers by Streamable HTTP server name, sent with every request; values
   *     usually come from environment variables through placeholders
   */
  public record Mcp(@DefaultValue @NotNull Map<String, Map<String, String>> headers) {
  }

  /**
   * Limits of the {@code INIT.md} rules.
   *
   * @param maxChars characters of the global and the project file together that go into the
   *     system prompt; the rest is cut
   */
  public record Instructions(@DefaultValue("8000") @Min(0) int maxChars) {
  }

  /**
   * Long-term memory.
   *
   * @param enabled whether a new session uses the memory; each session can switch it
   * @param maxChars characters of the memory entries in the system prompt; entries that
   *     do not fit are left out
   */
  public record Memory(
      @DefaultValue("true") boolean enabled, @DefaultValue("4000") @Min(0) int maxChars) {
  }

  /**
   * Skills.
   *
   * @param maxChars characters of the skills list in the system prompt; skills that do not fit
   *     are left out
   */
  public record Skills(@DefaultValue("4000") @Min(0) int maxChars) {
  }

  /**
   * Knowledge base; its embedding model is bound by {@code OllamaProperties}.
   *
   * @param enabled whether a new session searches the knowledge base; each session can switch it
   * @param maxChars characters of the found fragments in the system prompt of a model without
   *     tools; fragments that do not fit are left out
   * @param maxFileBytes largest file a folder or file source indexes; bigger files are skipped
   */
  public record Knowledge(
      @DefaultValue("true") boolean enabled,
      @DefaultValue("4000") @Min(0) int maxChars,
      @DefaultValue("1048576") @Min(1) long maxFileBytes) {
  }

  /**
   * Presentation of the model reasoning.
   */
  public enum ThinkingDisplay {
    /** Stream the reasoning text in a dim style. */
    STREAM,
    /** Show a single line with the reasoning duration and size. */
    SUMMARY
  }

  /**
   * Where the master key of {@code vault.json} is kept.
   *
   * @param masterKey key store; {@code auto} takes the macOS Keychain when it is there and the
   *     file {@code vault.key} otherwise
   */
  public record Secrets(@DefaultValue("auto") @NotNull MasterKeyStore masterKey) {
  }

  /**
   * Key stores of the master key.
   */
  public enum MasterKeyStore {
    /** The macOS Keychain if available, the file otherwise. */
    AUTO,
    /** The macOS Keychain. */
    KEYCHAIN,
    /** The file {@code vault.key} readable by the user only. */
    FILE
  }
}
