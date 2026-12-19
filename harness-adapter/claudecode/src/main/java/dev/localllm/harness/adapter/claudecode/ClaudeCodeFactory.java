package dev.localllm.harness.adapter.claudecode;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeOptions;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeProperties;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.adapter.claudecode.engine.ClaudeCodeEngine;
import dev.localllm.harness.adapter.claudecode.mapper.ClaudeCodeMapper;
import dev.localllm.harness.adapter.claudecode.process.ClaudeInstallation;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;
import dev.localllm.harness.application.port.out.ToolServerPort;

/**
 * Creates the Claude Code providers (ADR-013): each runs the installed {@code claude} with the
 * options of its configuration, see {@link ClaudeCodeOptions}, and the settings
 * {@code harness.claude-code.*} shared by all of them, see {@link ClaudeCodeProperties}.
 *
 * <p>There is no provider of the environment: the user adds one from the preset
 * {@value #PRESET}. The address and the headers of the configuration reach Claude Code as
 * {@code ANTHROPIC_BASE_URL} and {@code ANTHROPIC_CUSTOM_HEADERS}, the address only when it
 * differs from that of the Claude API.
 */
@Component
public class ClaudeCodeFactory implements LlmProviderFactory {

  /** Id of the Claude Code preset. */
  public static final String PRESET = "claude-code";

  /** Name of the provider for people. */
  public static final String DISPLAY_NAME = "Claude Code";

  /** Variable with the address of the API. */
  static final String BASE_URL_VARIABLE = "ANTHROPIC_BASE_URL";

  /** Variable with additional headers, one {@code Name: value} per line. */
  static final String HEADERS_VARIABLE = "ANTHROPIC_CUSTOM_HEADERS";

  private static final URI API_URL = URI.create("https://api.anthropic.com");
  private static final URI KEYS_PAGE = URI.create("https://platform.claude.com/keys/api-keys");
  private static final String PRESET_MODEL = "fable";
  private static final int CLAUDE_CONTEXT = 1_000_000;

  /**
   * Model aliases of Claude Code; the CLI has no model list. Every current Claude model has a
   * window of 1M tokens (model overview of the Claude API, checked on 2026-12-19).
   */
  private static final List<ProviderModel> PRESET_MODELS = List.of(
      new ProviderModel(PRESET_MODEL, CLAUDE_CONTEXT, true),
      new ProviderModel("opus", CLAUDE_CONTEXT, true),
      new ProviderModel("sonnet", CLAUDE_CONTEXT, true),
      new ProviderModel("haiku", CLAUDE_CONTEXT, true),
      new ProviderModel("opus[1m]", CLAUDE_CONTEXT, true),
      new ProviderModel("sonnet[1m]", CLAUDE_CONTEXT, true));

  private final ClaudeCodeProperties properties;
  private final ToolServerPort toolServers;
  private final StreamJsonReader reader;
  private final StreamJsonWriter writer;
  private final ClaudeCodeMapper mapper;
  private final ClaudeInstallation installation;
  private final Path chatDirectory;

  /**
   * Creates the factory that looks {@code claude} up in the environment of the harness.
   *
   * @param properties settings shared by the Claude Code providers
   * @param toolServers starts the MCP server of every agent process
   * @param reader reads the stdout lines of {@code claude}
   * @param writer writes its stdin lines
   * @param mapper converts the outcome of a turn
   */
  @Autowired
  public ClaudeCodeFactory(ClaudeCodeProperties properties, ToolServerPort toolServers,
      StreamJsonReader reader, StreamJsonWriter writer, ClaudeCodeMapper mapper) {
    this(properties, toolServers, reader, writer, mapper,
        new ClaudeInstallation(System.getenv(), properties.commandTimeout()),
        Path.of(System.getProperty("java.io.tmpdir")));
  }

  /**
   * Creates the factory with its own lookup of {@code claude}.
   *
   * @param properties settings shared by the Claude Code providers
   * @param toolServers starts the MCP server of every agent process
   * @param reader reads the stdout lines of {@code claude}
   * @param writer writes its stdin lines
   * @param mapper converts the outcome of a turn
   * @param installation finds {@code claude}
   * @param chatDirectory working directory of single model requests, such as a check
   */
  public ClaudeCodeFactory(ClaudeCodeProperties properties, ToolServerPort toolServers,
      StreamJsonReader reader, StreamJsonWriter writer, ClaudeCodeMapper mapper,
      ClaudeInstallation installation, Path chatDirectory) {
    this.properties = properties;
    this.toolServers = toolServers;
    this.reader = reader;
    this.writer = writer;
    this.mapper = mapper;
    this.installation = installation;
    this.chatDirectory = chatDirectory;
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.CLAUDE_CODE;
  }

  @Override
  public List<ProviderPreset> presets() {
    return List.of(new ProviderPreset(PRESET, DISPLAY_NAME, ProviderKind.CLAUDE_CODE, API_URL,
        PRESET_MODEL, false, KEYS_PAGE, false, PRESET_MODELS, ClaudeCodeOptions.ALL));
  }

  @Override
  public Optional<ProviderDefinition> environmentProvider() {
    return Optional.empty();
  }

  @Override
  public Optional<Secret> environmentSecret() {
    return Optional.empty();
  }

  @Override
  public LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey) {
    if (definition.kind() != ProviderKind.CLAUDE_CODE) {
      throw new IllegalArgumentException(
          "Provider " + definition.provider() + " is not a Claude Code provider");
    }
    Integer ownFallback = definition.fallbackContextLength();
    return new ClaudeCodeProviderAdapters(definition, apiKey.isPresent(), installation,
        executable -> new ClaudeCodeEngine(definition.provider(),
            settings(definition, apiKey, executable, properties.startupTimeout()), toolServers,
            reader, writer, mapper),
        ownFallback != null ? ownFallback : properties.fallbackContextLength(),
        properties.recheckAfter(), chatDirectory);
  }

  /**
   * Settings of the {@code claude} processes of a provider.
   *
   * @param definition configuration of the provider
   * @param apiKey its key
   * @param executable the found program
   * @param startupTimeout time a new process may take to connect the harness tools
   * @return the settings; the key only for the mode {@code api-key}
   */
  static ClaudeCodeSettings settings(ProviderDefinition definition, Optional<Secret> apiKey,
      Path executable, Duration startupTimeout) {
    Map<String, String> options = definition.options();
    ClaudeCodeAuth auth = ClaudeCodeAuth.of(options.get(ClaudeCodeOptions.AUTH));
    String maxTurns = options.get(ClaudeCodeOptions.MAX_TURNS);
    return new ClaudeCodeSettings(executable, auth,
        auth == ClaudeCodeAuth.API_KEY ? apiKey.map(Secret::reveal).orElse(null) : null,
        options.get(ClaudeCodeOptions.EFFORT),
        maxTurns == null ? null : Integer.valueOf(maxTurns),
        startupTimeout, environment(definition));
  }

  private static Map<String, String> environment(ProviderDefinition definition) {
    Map<String, String> variables = new LinkedHashMap<>();
    URI baseUrl = definition.baseUrl();
    if (!API_URL.equals(baseUrl)) {
      variables.put(BASE_URL_VARIABLE, baseUrl.toString());
    }
    if (!definition.headers().isEmpty()) {
      variables.put(HEADERS_VARIABLE, definition.headers().entrySet().stream()
          .map(header -> header.getKey() + ": " + header.getValue())
          .collect(Collectors.joining("\n")));
    }
    return variables;
  }
}
