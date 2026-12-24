package dev.localllm.harness.application.service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs the turns of a workflow node or of an agent the chat called: ordinary agent turns through
 * {@link ToolLoop}, or {@link AgentEngineTurn} for a provider that drives the loop itself, but
 * with a history in memory and a guard of their own.
 */
public class AgentTurns {

  private static final String EMPTY_REMINDER = "You ended your turn without a result. "
      + "Continue the task now: use the tools if needed, then write your complete result as "
      + "the answer.";

  private final ToolCallInspectorPort inspectorPort;
  private final PermissionSettingsPort settingsPort;
  private final ChatModelPort chatModelPort;
  private final AgentEnginePort agentEnginePort;
  private final ProviderCatalogPort providerCatalogPort;
  private final ContextMeter contextMeter;
  private final SystemPromptBuilder systemPromptBuilder;
  private final AgentPolicy policy;
  private final Clock clock;
  private final TurnApplicationMapper turnMapper;

  /**
   * Creates the runner.
   *
   * @param inspectorPort reads the arguments of the calls
   * @param settingsPort permission rules of the project
   * @param chatModelPort language model
   * @param agentEnginePort engines of the providers that drive the agent loop themselves
   * @param providerCatalogPort tells which providers those are
   * @param contextMeter measures the prompt against the context window
   * @param systemPromptBuilder builds the system prompt
   * @param policy limits of the agent loop
   * @param clock source of the time
   * @param turnMapper converts the outcome of a turn
   */
  public AgentTurns(
      ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort,
      ChatModelPort chatModelPort,
      AgentEnginePort agentEnginePort,
      ProviderCatalogPort providerCatalogPort,
      ContextMeter contextMeter,
      SystemPromptBuilder systemPromptBuilder,
      AgentPolicy policy,
      Clock clock,
      TurnApplicationMapper turnMapper) {
    this.inspectorPort = inspectorPort;
    this.settingsPort = settingsPort;
    this.chatModelPort = chatModelPort;
    this.agentEnginePort = agentEnginePort;
    this.providerCatalogPort = providerCatalogPort;
    this.contextMeter = contextMeter;
    this.systemPromptBuilder = systemPromptBuilder;
    this.policy = policy;
    this.clock = clock;
    this.turnMapper = turnMapper;
  }

  /**
   * Checks that the first request fits the context window: a model server may cut the beginning
   * of a prompt that is too long without a word.
   *
   * @param turn the first turn
   * @param tools tools offered to the model
   * @return why it does not fit; empty if it does
   */
  Optional<String> tooLong(ToolTurn turn, List<ToolSpec> tools) {
    List<ChatMessage> messages = systemPromptBuilder.requestMessages(
        TurnTools.promptContext(turn, tools, null), List.of());
    messages.add(new ChatMessage(Role.USER, turn.text()));
    ContextUsage usage = contextMeter.measure(messages, turn.provider(), turn.model());
    int used = usage.usedTokens() + tools.stream()
        .mapToInt(tool -> contextMeter.estimateTokens(tool.description() + tool.inputSchema()))
        .sum();
    return usage.budgetTokens() > 0 && used >= usage.budgetTokens()
        ? Optional.of("about " + used + " tokens, but the context window of " + turn.model()
            + " is " + usage.budgetTokens())
        : Optional.empty();
  }

  /**
   * Opens a session with an empty history.
   *
   * @param tools tools offered to the model
   * @param toolExecutorPort executes the allowed calls
   * @param approvalPort asks the user about the calls that need consent
   * @param output presentation of the turns
   * @param cancellation cancellation of these turns alone
   * @return the session, to be closed after the last turn
   */
  Session open(List<ToolSpec> tools, ToolExecutorPort toolExecutorPort, ApprovalPort approvalPort,
      TurnOutputPort output, TurnCancellation cancellation) {
    return open(tools, output, cancellation, new NodeSession(), new ToolCallGuard(
        toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation));
  }

  /**
   * Opens a session of an agent that works next to others.
   *
   * @param tools tools offered to the model
   * @param toolExecutorPort executes the allowed calls
   * @param approvalPort asks the user about the calls that need consent
   * @param output presentation of the turns
   * @param cancellation cancellation of these turns alone
   * @param session the empty history
   * @param writing right of the agent to change files, closed by the caller
   * @return the session, to be closed after the last turn
   */
  Session open(List<ToolSpec> tools, ToolExecutorPort toolExecutorPort, ApprovalPort approvalPort,
      TurnOutputPort output, TurnCancellation cancellation, NodeSession session,
      WriteAccess writing) {
    return open(tools, output, cancellation, session, new ToolCallGuard(
        toolExecutorPort, inspectorPort, settingsPort, approvalPort, cancellation, writing));
  }

  private Session open(List<ToolSpec> tools, TurnOutputPort output,
      TurnCancellation cancellation, NodeSession session, ToolCallGuard guard) {
    SessionRegistrar registrar = new SessionRegistrar(session, session, session, clock);
    return new Session(tools,
        new ToolLoop(session, registrar, chatModelPort, guard, output,
            new ConversationCompactor(session, chatModelPort, contextMeter), systemPromptBuilder,
            cancellation, policy, turnMapper),
        new AgentEngineTurn(providerCatalogPort, agentEnginePort, session, registrar, guard,
            output, systemPromptBuilder, cancellation, turnMapper));
  }

  /** Turns that share a history. */
  final class Session implements AutoCloseable {

    private final List<ToolSpec> tools;
    private final ToolLoop loop;
    private final AgentEngineTurn engineTurn;
    private @Nullable SessionId engineSession;
    private int completionTokens;

    private Session(List<ToolSpec> tools, ToolLoop loop, AgentEngineTurn engineTurn) {
      this.tools = tools;
      this.loop = loop;
      this.engineTurn = engineTurn;
    }

    private TurnResult run(ToolTurn turn) {
      TurnResult result;
      if (engineTurn.drives(turn.provider())) {
        engineSession = turn.sessionId();
        result = engineTurn.run(turn, tools);
      } else {
        result = loop.run(turn, tools);
      }
      completionTokens += result.completionTokens();
      return result;
    }

    /**
     * Runs a turn and reminds the agent once to finish the task if its answer is empty.
     *
     * @param turn the turn
     * @return the result of the last turn, whose answer may still be empty
     */
    TurnResult runToAnswer(ToolTurn turn) {
      TurnResult result = run(turn);
      return result.status() == TurnStatus.COMPLETED && result.content().isBlank()
          ? remind(turn, EMPTY_REMINDER) : result;
    }

    /**
     * Goes on with another message.
     *
     * @param turn the turn before
     * @param text the message
     * @return the result of the turn
     */
    TurnResult remind(ToolTurn turn, String text) {
      return run(turnMapper.toNextTurn(turn, text));
    }

    /**
     * Tells how much the model has written.
     *
     * @return tokens of all turns so far
     */
    int completionTokens() {
      return completionTokens;
    }

    @Override
    public void close() {
      if (engineSession != null) {
        agentEnginePort.close(engineSession);
      }
    }
  }
}
