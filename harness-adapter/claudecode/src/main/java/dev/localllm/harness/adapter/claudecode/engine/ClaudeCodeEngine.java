package dev.localllm.harness.adapter.claudecode.engine;

import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.uuid.Generators;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.adapter.claudecode.dto.McpServerStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.ModelUsageDto;
import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;
import dev.localllm.harness.adapter.claudecode.mapper.ClaudeCodeMapper;
import dev.localllm.harness.adapter.claudecode.process.ClaudeCodeProcess;
import dev.localllm.harness.adapter.claudecode.process.LaunchSpec;
import dev.localllm.harness.adapter.claudecode.protocol.StreamEvent;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.ToolServer;
import dev.localllm.harness.application.port.out.ToolServerPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Agent engine on Claude Code: one long-lived {@code claude} process per harness session
 * (ADR-013, п. 9).
 *
 * <p>The first turn of a session starts the process with {@code --session-id}, or with
 * {@code --resume} when the turn brings the state of an earlier process. An agent process gets
 * its own MCP server; before the first message the engine asks {@code mcp_status} and does not
 * start the turn while the server {@code harness} is not connected, because Claude Code would run
 * the turn without tools. A turn whose model, mode, directory, system prompt or tools differ
 * from those of the process gets a new process that resumes the same Claude Code session.
 *
 * <p>Cancellation sends the control request {@code interrupt}: the turn ends with an interrupted
 * {@code result} and the process stays. A cancellation that comes while the process still starts
 * ends the turn before its message is sent. The provider state of every answer is the Claude Code
 * {@code session_id}.
 */
public final class ClaudeCodeEngine implements AgentEnginePort, AutoCloseable {

  private static final ToolGateway NO_TOOLS = new ToolGateway() {
    @Override
    public List<ToolSpec> tools() {
      return List.of();
    }

    @Override
    public ToolResult call(ToolCall call) {
      return ToolResult.rejected(call, "the compaction calls no tools");
    }
  };

  /** Name of the MCP server in the configuration; its tools are {@code mcp__harness__*}. */
  static final String HARNESS_SERVER = "harness";

  private static final Logger log = LoggerFactory.getLogger(ClaudeCodeEngine.class);

  private static final String CONNECTED = "connected";
  private static final String PENDING = "pending";
  private static final String MCP_STATUS = "mcp_status";
  /** Pause between two {@code mcp_status} while the server {@code harness} is pending. */
  private static final Duration STATUS_POLL = Duration.ofMillis(200);
  private static final String ERROR_DURING_EXECUTION = "error_during_execution";
  private static final String ERROR_MAX_TURNS = "error_max_turns";

  private final ProviderId provider;
  private final ClaudeCodeSettings settings;
  private final ToolServerPort toolServers;
  private final StreamJsonReader reader;
  private final StreamJsonWriter writer;
  private final ClaudeCodeMapper mapper;
  private final Map<SessionId, EngineSession> sessions = new ConcurrentHashMap<>();
  private final Map<SessionId, EngineUsage> usages = new ConcurrentHashMap<>();
  /** Whether the running turn of a session was cancelled, from before its process starts. */
  private final Map<SessionId, AtomicBoolean> cancellations = new ConcurrentHashMap<>();
  private final Object startLock = new Object();

  /**
   * Creates the engine; no process is started yet.
   *
   * @param provider provider the engine serves
   * @param settings settings of the provider instance
   * @param toolServers starts the MCP server of every agent process
   * @param reader reads the stdout lines
   * @param writer writes the stdin lines
   * @param mapper converts the outcome of a turn
   */
  public ClaudeCodeEngine(ProviderId provider, ClaudeCodeSettings settings,
      ToolServerPort toolServers, StreamJsonReader reader, StreamJsonWriter writer,
      ClaudeCodeMapper mapper) {
    this.provider = provider;
    this.settings = settings;
    this.toolServers = toolServers;
    this.reader = reader;
    this.writer = writer;
    this.mapper = mapper;
  }

  @Override
  public ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
      TurnOutputPort output) {
    AtomicBoolean cancelled = new AtomicBoolean();
    cancellations.put(request.sessionId(), cancelled);
    try {
      return runTurn(request, tools, output, cancelled);
    } finally {
      cancellations.remove(request.sessionId(), cancelled);
    }
  }

  private ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
      TurnOutputPort output, AtomicBoolean cancelled) {
    EngineSession session = session(request, tools);
    session.turn().lock();
    ToolServer server = session.server();
    try {
      session.startTurn();
      if (cancelled.get()) {
        // Claude Code cannot resume a session without messages, so the process is not kept.
        discard(request.sessionId(), session);
        return ChatCompletion.cancelledBeforeStart();
      }
      if (server != null) {
        server.bind(tools);
      }
      session.process().send(writer.userMessage(request.text()));
      return await(request, session, new TurnCollector(output, request.thinkingEnabled()));
    } catch (UncheckedIOException e) {
      discard(request.sessionId(), session);
      throw failed(e.getMessage() + stderr(session), e);
    } catch (InterruptedException e) {
      session.interrupt(writer);
      Thread.currentThread().interrupt();
      throw failed("the turn was interrupted", e);
    } finally {
      if (server != null) {
        server.unbind();
      }
      session.turn().unlock();
    }
  }

  /**
   * Sends {@code /compact} to the Claude Code session: to the running process, or to a process
   * that resumes the stored session. A session Claude Code does not know yet is not compacted.
   */
  @Override
  public CompactionOutcome compact(AgentEngineRequest request) {
    EngineSession running = live(request.sessionId());
    if (running == null && stateOf(request.engineState()) == null) {
      return new CompactionOutcome(false, false, 0, 0);
    }
    EngineSession session = running != null ? running : session(request, NO_TOOLS);
    session.turn().lock();
    try {
      session.startTurn();
      session.process().send(writer.userMessage(request.text()));
      return awaitCompaction(request, session);
    } catch (UncheckedIOException e) {
      discard(request.sessionId(), session);
      throw failed(e.getMessage() + stderr(session), e);
    } catch (InterruptedException e) {
      session.interrupt(writer);
      Thread.currentThread().interrupt();
      throw failed("the compaction was interrupted", e);
    } finally {
      session.turn().unlock();
    }
  }

  /**
   * Counters of the last turn of a session; the cost is summed over the turns since the start of
   * the harness.
   */
  @Override
  public Optional<EngineUsage> usage(SessionId sessionId) {
    return Optional.ofNullable(usages.get(sessionId));
  }

  @Override
  public void cancel(SessionId sessionId) {
    AtomicBoolean cancelled = cancellations.get(sessionId);
    if (cancelled != null) {
      cancelled.set(true);
    }
    EngineSession session = sessions.get(sessionId);
    if (session != null && session.turn().isLocked()) {
      session.interrupt(writer);
    }
  }

  @Override
  public void close(SessionId sessionId) {
    EngineSession session = sessions.remove(sessionId);
    if (session != null) {
      session.close();
    }
  }

  /**
   * Closes the processes of every session, when the provider is replaced or the harness exits.
   */
  @Override
  public void close() {
    sessions.keySet().forEach(this::close);
  }

  private ChatCompletion await(AgentEngineRequest request, EngineSession session,
      TurnCollector collector) throws InterruptedException {
    Instant started = Instant.now();
    while (true) {
      StreamEvent event = session.process().next();
      switch (event) {
        case StreamEvent.EndOfStream _ -> {
          discard(request.sessionId(), session);
          throw failed("claude exited before the turn ended" + stderr(session), null);
        }
        case StreamEvent.SessionInit init -> session.claudeSessionId(init.sessionId());
        case StreamEvent.Result result -> {
          session.claudeSessionId(result.result().sessionId());
          ChatCompletion completion = complete(result.result(), session, collector,
              Duration.between(started, Instant.now()));
          record(request, result.result(), completion.usage().promptTokens());
          return completion;
        }
        case StreamEvent.ControlResponse _ -> {
          // The answer to an interrupt; the turn still ends with its result.
        }
        default -> collector.accept(event);
      }
    }
  }

  private CompactionOutcome awaitCompaction(AgentEngineRequest request, EngineSession session)
      throws InterruptedException {
    StreamEvent.CompactBoundary boundary = null;
    while (true) {
      StreamEvent event = session.process().next();
      switch (event) {
        case StreamEvent.EndOfStream _ -> {
          discard(request.sessionId(), session);
          throw failed("claude exited before the compaction ended" + stderr(session), null);
        }
        case StreamEvent.SessionInit init -> session.claudeSessionId(init.sessionId());
        case StreamEvent.CompactBoundary compacted -> boundary = compacted;
        case StreamEvent.Result result -> {
          session.claudeSessionId(result.result().sessionId());
          if (result.result().isError()) {
            throw failed(failure(result.result()), null);
          }
          if (boundary == null) {
            return new CompactionOutcome(false, false, 0, 0);
          }
          int after = boundary.postTokens();
          usages.computeIfPresent(request.sessionId(), (id, usage) -> new EngineUsage(
              usage.provider(), usage.model(), after, usage.contextWindow(),
              usage.maxOutputTokens(), usage.totalCostUsd() + result.result().totalCostUsd()));
          return new CompactionOutcome(true, true, boundary.preTokens(), after);
        }
        default -> {
          // The compaction streams no answer.
        }
      }
    }
  }

  private @Nullable EngineSession live(SessionId sessionId) {
    EngineSession session = sessions.get(sessionId);
    return session != null && session.process().isAlive() ? session : null;
  }

  /** Keeps the counters of a finished turn for {@link #usage}. */
  private void record(AgentEngineRequest request, ResultEventDto result, int usedTokens) {
    Map<String, ModelUsageDto> models = result.modelUsage() == null
        ? Map.of() : result.modelUsage();
    Map.Entry<String, ModelUsageDto> main = models.entrySet().stream()
        .max(Comparator.comparingDouble(entry -> entry.getValue().costUSD()))
        .orElse(null);
    usages.merge(request.sessionId(), new EngineUsage(provider,
            main == null ? request.model() : main.getKey(), usedTokens,
            main == null ? 0 : main.getValue().contextWindow(),
            main == null ? 0 : main.getValue().maxOutputTokens(), result.totalCostUsd()),
        (previous, current) -> new EngineUsage(current.provider(), current.model(),
            current.usedTokens() > 0 ? current.usedTokens() : previous.usedTokens(),
            current.contextWindow() > 0 ? current.contextWindow() : previous.contextWindow(),
            current.maxOutputTokens() > 0 ? current.maxOutputTokens() : previous.maxOutputTokens(),
            previous.totalCostUsd() + current.totalCostUsd()));
  }

  private ChatCompletion complete(ResultEventDto result, EngineSession session,
      TurnCollector collector, Duration measured) {
    TurnStatus status = TurnStatus.COMPLETED;
    String content = result.result();
    if (result.isError()) {
      if (!interrupted(result, session)) {
        throw failed(failure(result), null);
      }
      status = TurnStatus.CANCELLED;
      content = null;
    }
    Duration elapsed = result.durationMs() > 0 ? Duration.ofMillis(result.durationMs()) : measured;
    return mapper.toCompletion(content == null ? collector.partialAnswer() : content, status,
        mapper.toTokenUsageOrEmpty(result.usage()), elapsed,
        new ProviderState(provider, session.claudeSessionId()));
  }

  private EngineSession session(AgentEngineRequest request, ToolGateway tools) {
    LaunchKey key = new LaunchKey(request.model(), request.mode(), request.workingDirectory(),
        request.systemPrompt(), toolNames(request, tools));
    synchronized (startLock) {
      EngineSession current = sessions.get(request.sessionId());
      if (current != null && current.key().equals(key) && current.process().isAlive()) {
        return current;
      }
      String resumeId = current != null
          ? current.claudeSessionId()
          : stateOf(request.engineState());
      if (current != null) {
        discard(request.sessionId(), current);
      }
      EngineSession started = start(request, tools, key, resumeId);
      sessions.put(request.sessionId(), started);
      return started;
    }
  }

  private EngineSession start(AgentEngineRequest request, ToolGateway tools, LaunchKey key,
      @Nullable String resumeId) {
    String claudeSessionId = resumeId != null
        ? resumeId : Generators.timeBasedEpochGenerator().generate().toString();
    ToolServer server = null;
    String mcpConfig = null;
    if (request.mode() == PromptMode.AGENT) {
      server = toolServers.start(tools.tools());
      mcpConfig = writer.mcpConfig(
          HARNESS_SERVER, server.endpoint().toString(), server.bearerToken());
    }
    ClaudeCodeProcess process;
    try {
      process = ClaudeCodeProcess.start(new LaunchSpec(settings, request.model(), request.mode(),
          request.workingDirectory(), request.systemPrompt(), mcpConfig, claudeSessionId,
          resumeId != null), reader);
    } catch (UncheckedIOException e) {
      if (server != null) {
        server.close();
      }
      throw unavailable(String.valueOf(e.getMessage()), e);
    }
    EngineSession session = new EngineSession(key, process, server, claudeSessionId);
    if (server != null) {
      try {
        awaitHarnessServer(session);
      } catch (RuntimeException e) {
        session.close();
        throw e;
      }
    }
    log.debug("Claude Code session {} runs for harness session {}", claudeSessionId,
        request.sessionId());
    return session;
  }

  /**
   * Asks {@code mcp_status} until the server {@code harness} leaves {@code pending}: Claude Code
   * answers at once, while it may still be connecting. The server must end up connected before
   * the startup timeout.
   */
  private void awaitHarnessServer(EngineSession session) {
    Instant deadline = Instant.now().plus(settings.startupTimeout());
    try {
      while (!connected(askHarnessStatus(session, deadline), deadline)) {
        Thread.sleep(STATUS_POLL);
      }
    } catch (UncheckedIOException e) {
      throw unavailable("claude exited at start" + stderr(session), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw unavailable("the start of claude was interrupted", e);
    }
  }

  /**
   * Whether the server {@code harness} is connected; {@code false} while it is pending and there
   * is time to ask again. Any other state, or no time left, fails the start.
   */
  private boolean connected(McpServerStatusDto harness, Instant deadline) {
    if (CONNECTED.equals(harness.status())) {
      return true;
    }
    if (!PENDING.equals(harness.status())) {
      throw unavailable("the MCP server harness is " + harness.status()
          + (harness.error() == null ? "" : ": " + harness.error()), null);
    }
    if (Instant.now().plus(STATUS_POLL).isAfter(deadline)) {
      throw unavailable("the MCP server harness did not connect in "
          + settings.startupTimeout().toSeconds() + " s", null);
    }
    return false;
  }

  /** Sends one {@code mcp_status} and returns the state of the server {@code harness}. */
  private McpServerStatusDto askHarnessStatus(EngineSession session, Instant deadline)
      throws InterruptedException {
    String requestId = session.nextRequestId();
    session.process().send(writer.controlRequest(requestId, MCP_STATUS));
    StreamEvent event = nextAtStart(session, deadline);
    while (!(event instanceof StreamEvent.ControlResponse response
        && requestId.equals(response.requestId()))) {
      event = nextAtStart(session, deadline);
    }
    return harnessServer(response);
  }

  /** The next event before the deadline; the end of the stream or the deadline fail the start. */
  private StreamEvent nextAtStart(EngineSession session, Instant deadline)
      throws InterruptedException {
    Duration left = Duration.between(Instant.now(), deadline);
    StreamEvent event = left.isNegative() ? null : session.process().next(left);
    if (event == null) {
      throw unavailable("Claude Code did not report its MCP servers in "
          + settings.startupTimeout().toSeconds() + " s", null);
    }
    if (event instanceof StreamEvent.EndOfStream) {
      throw unavailable("claude exited at start" + stderr(session), null);
    }
    return event;
  }

  private McpServerStatusDto harnessServer(StreamEvent.ControlResponse response) {
    if (!response.success()) {
      throw unavailable("mcp_status failed: " + response.error(), null);
    }
    return reader.mcpStatus(response).mcpServers().stream()
        .filter(server -> HARNESS_SERVER.equals(server.name()))
        .findFirst()
        .orElseThrow(() -> unavailable("Claude Code did not load the MCP server harness", null));
  }

  private void discard(SessionId sessionId, EngineSession session) {
    sessions.remove(sessionId, session);
    session.close();
  }

  private static boolean interrupted(ResultEventDto result, EngineSession session) {
    String reason = result.terminalReason();
    return (reason != null && reason.startsWith("aborted"))
        || (session.cancelRequested() && ERROR_DURING_EXECUTION.equals(result.subtype()));
  }

  private static String failure(ResultEventDto result) {
    String text = result.result();
    if (text != null && !text.isBlank()) {
      return result.apiErrorStatus() == null
          ? text : text + " (HTTP " + result.apiErrorStatus() + ")";
    }
    if (ERROR_MAX_TURNS.equals(result.subtype())) {
      return "Claude Code reached the turn limit (--max-turns)";
    }
    return "Claude Code ended the turn with " + result.subtype();
  }

  private static Set<String> toolNames(AgentEngineRequest request, ToolGateway tools) {
    if (request.mode() != PromptMode.AGENT) {
      return Set.of();
    }
    return tools.tools().stream().map(ToolSpec::name).collect(Collectors.toUnmodifiableSet());
  }

  private @Nullable String stateOf(@Nullable ProviderState state) {
    return state != null && state.provider().equals(provider) && !state.data().isBlank()
        ? state.data() : null;
  }

  private static String stderr(EngineSession session) {
    String tail = session.process().stderrTail();
    return tail.isEmpty() ? "" : ":\n" + tail;
  }

  private AgentEngineUnavailableException unavailable(String detail, @Nullable Throwable cause) {
    return new AgentEngineUnavailableException(provider, ProviderKind.CLAUDE_CODE, detail, cause);
  }

  private AgentEngineFailedException failed(String detail, @Nullable Throwable cause) {
    return new AgentEngineFailedException(provider, ProviderKind.CLAUDE_CODE, detail, cause);
  }
}
