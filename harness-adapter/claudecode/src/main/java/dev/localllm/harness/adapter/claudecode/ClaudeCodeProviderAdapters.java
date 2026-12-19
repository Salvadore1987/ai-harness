package dev.localllm.harness.adapter.claudecode;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeOptions;
import dev.localllm.harness.adapter.claudecode.engine.ClaudeCodeEngine;
import dev.localllm.harness.adapter.claudecode.process.ClaudeInstallation;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * One Claude Code provider: the agent engine that runs its turns, the models of its
 * configuration and whether {@code claude} can be run.
 *
 * <p>Nothing is started when the provider is created. The program is found and its version asked
 * on the first check of availability; the engine is created with the first turn. A provider found
 * available stays so; an unavailable one is checked again after
 * {@code harness.claude-code.recheck-after}, so that a {@code claude} installed meanwhile is
 * picked up.
 */
public class ClaudeCodeProviderAdapters implements LlmProviderAdapters {

  private static final Logger log = LoggerFactory.getLogger(ClaudeCodeProviderAdapters.class);

  private static final EnumSet<ModelCapability> CAPABILITIES =
      EnumSet.of(ModelCapability.THINKING, ModelCapability.TOOLS);

  private final ProviderDefinition definition;
  private final ClaudeCodeAuth auth;
  private final boolean hasKey;
  private final ClaudeInstallation installation;
  private final Function<Path, ClaudeCodeEngine> engines;
  private final int fallbackContextLength;
  private final Duration recheckAfter;
  private final AgentEnginePort engineHandle = new EngineHandle();
  private final ClaudeCodeChatAdapter chatAdapter;
  private final Object lock = new Object();
  private @Nullable ClaudeCodeEngine engine;
  private @Nullable Instant unavailableSince;
  private boolean available;

  /**
   * Creates the provider.
   *
   * @param definition configuration of the provider
   * @param hasKey whether an API key is configured
   * @param installation finds {@code claude} and asks its version
   * @param engines creates the engine for the found program
   * @param fallbackContextLength context window of a model the configuration does not know
   * @param recheckAfter how long a failed check of {@code claude} is kept
   * @param chatDirectory working directory of single model requests
   */
  public ClaudeCodeProviderAdapters(ProviderDefinition definition, boolean hasKey,
      ClaudeInstallation installation, Function<Path, ClaudeCodeEngine> engines,
      int fallbackContextLength, Duration recheckAfter, Path chatDirectory) {
    this.definition = definition;
    this.auth = ClaudeCodeAuth.of(definition.options().get(ClaudeCodeOptions.AUTH));
    this.hasKey = hasKey;
    this.installation = installation;
    this.engines = engines;
    this.fallbackContextLength = fallbackContextLength;
    this.recheckAfter = recheckAfter;
    this.chatAdapter = new ClaudeCodeChatAdapter(engineHandle, chatDirectory);
  }

  @Override
  public ProviderId provider() {
    return definition.provider();
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.CLAUDE_CODE;
  }

  @Override
  public String displayName() {
    return definition.displayName();
  }

  /**
   * Whether {@code claude} is found and answers {@code --version}, and the mode {@code api-key}
   * has its key.
   *
   * @return availability
   */
  @Override
  public boolean isAvailable() {
    if (auth == ClaudeCodeAuth.API_KEY && !hasKey) {
      return false;
    }
    synchronized (lock) {
      Instant since = unavailableSince;
      if (available || (since != null && Instant.now().isBefore(since.plus(recheckAfter)))) {
        return available;
      }
      Optional<String> version = executable().flatMap(installation::version);
      available = version.isPresent();
      unavailableSince = available ? null : Instant.now();
      version.ifPresentOrElse(
          found -> log.debug("Provider {} runs Claude Code {}", provider(), found),
          () -> log.info("Provider {}: claude is not found or does not answer --version",
              provider()));
      return available;
    }
  }

  @Override
  public String defaultModel() {
    return definition.defaultModel();
  }

  @Override
  public ProviderCapabilities capabilities() {
    return ProviderCapabilities.AGENT_ENGINE;
  }

  @Override
  public Optional<AgentEnginePort> agentEngine() {
    return Optional.of(engineHandle);
  }

  @Override
  public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
    return chatAdapter.stream(request, chunkConsumer);
  }

  @Override
  public void cancelActive() {
    chatAdapter.cancelActive();
  }

  /**
   * Lists the models of the configuration, the default model first if no model names it: the
   * CLI has no model list.
   *
   * @return models
   */
  @Override
  public List<ModelInfo> listModels() {
    List<ModelInfo> models = new ArrayList<>();
    if (definition.models().stream().noneMatch(model -> model.name().equals(defaultModel()))) {
      models.add(model(defaultModel()));
    }
    definition.models().forEach(model -> models.add(model(model.name())));
    return List.copyOf(models);
  }

  @Override
  public Optional<ModelInfo> findModel(String name) {
    return listModels().stream().filter(model -> model.name().equals(name)).findFirst();
  }

  /**
   * Context window from the configuration; Claude Code reports the real one with every turn.
   *
   * @param model model name
   * @return window of the model in the configuration, else the fallback window
   */
  @Override
  public int contextLength(String model) {
    return definition.models().stream()
        .filter(known -> known.name().equals(model))
        .map(ProviderModel::contextLength)
        .filter(length -> length != null)
        .findFirst()
        .orElse(fallbackContextLength);
  }

  /**
   * Stops the {@code claude} processes of the provider.
   */
  @Override
  public void close() {
    ClaudeCodeEngine started;
    synchronized (lock) {
      started = engine;
      engine = null;
    }
    if (started != null) {
      started.close();
    }
  }

  private Optional<Path> executable() {
    return installation.locate(definition.options().get(ClaudeCodeOptions.EXECUTABLE));
  }

  private ClaudeCodeEngine engine() {
    synchronized (lock) {
      ClaudeCodeEngine current = engine;
      if (current != null) {
        return current;
      }
      if (auth == ClaudeCodeAuth.API_KEY && !hasKey) {
        throw unavailable("the sign-in mode api-key needs an API key");
      }
      Path program = executable().orElseThrow(() -> unavailable(
          definition.options().containsKey(ClaudeCodeOptions.EXECUTABLE)
              ? "claude is not executable at " + definition.options()
                  .get(ClaudeCodeOptions.EXECUTABLE)
              : "claude is not found in PATH or in the PATH of the login shell"));
      ClaudeCodeEngine created = engines.apply(program);
      engine = created;
      return created;
    }
  }

  private @Nullable ClaudeCodeEngine started() {
    synchronized (lock) {
      return engine;
    }
  }

  private AgentEngineUnavailableException unavailable(String detail) {
    return new AgentEngineUnavailableException(provider(), ProviderKind.CLAUDE_CODE, detail, null);
  }

  private static ModelInfo model(String name) {
    return new ModelInfo(name, "", "", CAPABILITIES);
  }

  /** The engine of the provider, created with the first turn. */
  private final class EngineHandle implements AgentEnginePort {

    @Override
    public ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
        TurnOutputPort output) {
      return engine().runTurn(request, tools, output);
    }

    @Override
    public CompactionOutcome compact(AgentEngineRequest request) {
      return engine().compact(request);
    }

    @Override
    public Optional<EngineUsage> usage(SessionId sessionId) {
      ClaudeCodeEngine current = started();
      return current == null ? Optional.empty() : current.usage(sessionId);
    }

    @Override
    public void cancel(SessionId sessionId) {
      ClaudeCodeEngine current = started();
      if (current != null) {
        current.cancel(sessionId);
      }
    }

    @Override
    public void close(SessionId sessionId) {
      ClaudeCodeEngine current = started();
      if (current != null) {
        current.close(sessionId);
      }
    }
  }
}
