package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs a turn of a provider that drives the agent loop itself: the whole turn goes to its
 * {@link AgentEnginePort}, and the harness only supplies the system prompt and the tools and
 * keeps the feed of the turn.
 *
 * <p>The history of the model lives in the engine. The harness history stores the user message,
 * every tool call with its result and the answer, for display, {@code /resume} and export; the
 * answer carries the engine state, which the next turn of the provider gets back. The history is
 * never compacted here: the engine compacts its own.
 */
public class AgentEngineTurn {

  /** Command of the engine that compacts its history. */
  static final String COMPACT_COMMAND = "/compact";

  private final ProviderCatalogPort providerCatalogPort;
  private final AgentEnginePort agentEnginePort;
  private final ConversationPort conversationPort;
  private final SessionRegistrar sessionRegistrar;
  private final ToolCallGuard toolCallGuard;
  private final TurnOutputPort turnOutputPort;
  private final SystemPromptBuilder systemPromptBuilder;
  private final TurnCancellation cancellation;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the engine path.
   *
   * @param providerCatalogPort tells which providers drive the agent loop
   * @param agentEnginePort engines of those providers
   * @param conversationPort conversation history storage
   * @param sessionRegistrar stores the session metadata on the first turn
   * @param toolCallGuard runs the tool calls of the engine that the user allows
   * @param turnOutputPort presentation of the streamed turn and the tool calls
   * @param systemPromptBuilder builds the system prompt handed to the engine
   * @param cancellation cancellation request set by {@link CancelTurnService}
   * @param mapper converts outcomes into results
   */
  public AgentEngineTurn(
      ProviderCatalogPort providerCatalogPort,
      AgentEnginePort agentEnginePort,
      ConversationPort conversationPort,
      SessionRegistrar sessionRegistrar,
      ToolCallGuard toolCallGuard,
      TurnOutputPort turnOutputPort,
      SystemPromptBuilder systemPromptBuilder,
      TurnCancellation cancellation,
      TurnApplicationMapper mapper) {
    this.providerCatalogPort = providerCatalogPort;
    this.agentEnginePort = agentEnginePort;
    this.conversationPort = conversationPort;
    this.sessionRegistrar = sessionRegistrar;
    this.toolCallGuard = toolCallGuard;
    this.turnOutputPort = turnOutputPort;
    this.systemPromptBuilder = systemPromptBuilder;
    this.cancellation = cancellation;
    this.mapper = mapper;
  }

  /**
   * Tells whether the turns of a provider go to its engine.
   *
   * @param provider provider of the turn
   * @return {@code true} if the provider drives the agent loop; {@code false} for an unknown
   *     provider, whose turn then fails on the usual path
   */
  public boolean drives(ProviderId provider) {
    return providerCatalogPort.find(provider)
        .map(ProviderInfo::capabilities)
        .map(capabilities -> capabilities.drivesAgentLoop())
        .orElse(false);
  }

  /**
   * Runs the turn in the engine of its provider.
   *
   * @param turn the turn
   * @param tools harness tools the engine may call; empty for a turn without tools
   * @return result of the turn
   */
  public TurnResult run(ToolTurn turn, List<ToolSpec> tools) {
    cancellation.start();
    try {
      return runTurn(turn, tools);
    } finally {
      cancellation.finish();
    }
  }

  private TurnResult runTurn(ToolTurn turn, List<ToolSpec> tools) {
    // No question for the memory: an engine restarts when its system prompt changes.
    String systemPrompt = systemPromptBuilder.build(new PromptContext(turn.mode(),
        turn.workingDirectory(), turn.memoryEnabled(), TurnTools.hasMemoryTools(tools),
        TurnTools.hasSkillTool(tools), TurnTools.hasKnowledgeTool(tools),
        TurnTools.hasPlanTool(tools), null, null)).text();
    AgentEngineRequest request = new AgentEngineRequest(turn.sessionId(),
        turn.workingDirectory(), turn.provider(), turn.model(), turn.mode(),
        turn.thinkingEnabled(), systemPrompt, turn.text(), engineState(turn));
    EngineTurnRecord record = new EngineTurnRecord(turn, conversationPort, sessionRegistrar);
    ThinkingCollector output = new ThinkingCollector(turnOutputPort);

    ChatCompletion completion = cancellation.isRequested()
        ? ChatCompletion.cancelledBeforeStart()
        : agentEnginePort.runTurn(request,
            new TurnToolGateway(
                turn, tools, toolCallGuard, turnOutputPort, cancellation, record),
            output);

    record.append(ChatMessage.assistant(
        completion.historyContent(), List.of(), completion.providerState()));
    if (!output.thinking.isEmpty()) {
      conversationPort.recordThinking(turn.sessionId(), output.thinking.toString());
    }
    TurnResult result = mapper.toTurnResult(completion);
    turnOutputPort.onComplete(result);
    return result;
  }

  /**
   * Compacts the history the engine keeps for a session, as {@code /compact} of Claude Code.
   *
   * @param sessionId the session
   * @param workingDirectory directory of the session, where the engine keeps its history
   * @param provider provider of the session, one that drives the agent loop
   * @param model model of the session
   * @return outcome with the tokens before and after, as the engine counts them
   */
  public CompactionOutcome compact(SessionId sessionId, Path workingDirectory,
      ProviderId provider, String model) {
    return agentEnginePort.compact(new AgentEngineRequest(sessionId, workingDirectory, provider,
        model, PromptMode.CHAT, false, "", COMPACT_COMMAND, engineState(sessionId, provider)));
  }

  /**
   * Tells how full the context of a session is, as the engine of its provider reported it.
   *
   * @param sessionId the session
   * @param provider provider of the session
   * @return what the engine reported with the last turn of this provider; empty for a provider
   *     without an engine or before the first turn since the start
   */
  public Optional<EngineUsage> usage(SessionId sessionId, ProviderId provider) {
    if (!drives(provider)) {
      return Optional.empty();
    }
    return agentEnginePort.usage(sessionId)
        .filter(usage -> usage.provider().equals(provider));
  }

  /** State of the engine stored with the last answer of the same provider in the session. */
  private @Nullable ProviderState engineState(ToolTurn turn) {
    return engineState(turn.sessionId(), turn.provider());
  }

  private @Nullable ProviderState engineState(SessionId sessionId, ProviderId provider) {
    List<ChatMessage> history = conversationPort.history(sessionId);
    for (ChatMessage message : history.reversed()) {
      ProviderState state = message.providerState();
      if (message.role() == Role.ASSISTANT && state != null
          && state.provider().equals(provider)) {
        return state;
      }
    }
    return null;
  }

  /** Passes the stream on and keeps the reasoning for {@link ConversationPort#recordThinking}. */
  private static final class ThinkingCollector implements TurnOutputPort {

    private final TurnOutputPort delegate;
    private final StringBuilder thinking = new StringBuilder();

    private ThinkingCollector(TurnOutputPort delegate) {
      this.delegate = delegate;
    }

    @Override
    public synchronized void onThinking(String text) {
      thinking.append(text);
      delegate.onThinking(text);
    }

    @Override
    public void onContent(String text) {
      delegate.onContent(text);
    }

    @Override
    public void onToolCall(ToolCall call) {
      delegate.onToolCall(call);
    }

    @Override
    public void onToolResult(ToolResult result) {
      delegate.onToolResult(result);
    }

    @Override
    public void onComplete(TurnResult result) {
      delegate.onComplete(result);
    }

    @Override
    public void onCompaction(CompactionResult result) {
      delegate.onCompaction(result);
    }

    @Override
    public void onMemoryChanged(MemoryChangeResult change) {
      delegate.onMemoryChanged(change);
    }
  }
}
