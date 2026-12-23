package dev.localllm.harness.application.service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextUsage;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TokenUsage;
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
 * Runs one visit of an agent node of a workflow as an ordinary agent turn (ADR-014): through
 * {@link ToolLoop}, or {@link AgentEngineTurn} for a provider that drives the loop itself.
 *
 * <p>Every visit gets its own history in memory, tools and guard. It runs in the mode
 * {@code auto}, or in the stricter one of its agent; a call that would need the consent of the
 * user is refused without a question. An agent with several outcomes chooses one with
 * {@code workflow_outcome} and is reminded once if it did not. An agent that ends
 * its turn with an empty answer is reminded once to finish the task: an empty result would pass
 * on as success and send the run round its loop for nothing.
 */
public class NodeExecutor {

  /** Nobody is asked, so the guard tells the model that the call needs the consent of the user. */
  private static final ApprovalPort NOBODY = request -> CompletableFuture.failedFuture(
      new IllegalStateException("A workflow node asks no questions"));

  private final ToolExecutorPort toolExecutorPort;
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
  private final WorkflowApplicationMapper workflowMapper;
  private final AgentApplicationMapper agentMapper;

  /**
   * Creates the executor.
   *
   * @param toolExecutorPort all registered tools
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
   * @param workflowMapper builds the turns of a node
   * @param agentMapper builds the profile of a node
   */
  public NodeExecutor(
      ToolExecutorPort toolExecutorPort,
      ToolCallInspectorPort inspectorPort,
      PermissionSettingsPort settingsPort,
      ChatModelPort chatModelPort,
      AgentEnginePort agentEnginePort,
      ProviderCatalogPort providerCatalogPort,
      ContextMeter contextMeter,
      SystemPromptBuilder systemPromptBuilder,
      AgentPolicy policy,
      Clock clock,
      TurnApplicationMapper turnMapper,
      WorkflowApplicationMapper workflowMapper,
      AgentApplicationMapper agentMapper) {
    this.toolExecutorPort = toolExecutorPort;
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
    this.workflowMapper = workflowMapper;
    this.agentMapper = agentMapper;
  }

  /**
   * Runs the agent until it has answered and chosen an outcome.
   *
   * @param visit the node and what its prompt is filled with
   * @param output presentation of the visit; a reminder is a second turn there
   * @param cancellation cancellation of this visit, from {@link TurnCancellation#forSingleTurn()}
   * @return the answer with the outcome, or without one if the visit was cancelled
   * @throws WorkflowNodeFailedException if the agent gave no usable result
   */
  public NodeResult execute(NodeVisit visit, TurnOutputPort output,
      TurnCancellation cancellation) {
    AgentProfile profile = agentMapper.toProfile(visit.node(), visit.agent());
    NodeTools tools =
        new NodeTools(visit.node(), profile.tools(), toolExecutorPort, inspectorPort);
    ToolTurn turn = workflowMapper.toToolTurn(visit, profile, prompt(visit, tools.choices()));
    List<ToolSpec> specs = tools.available();
    requireFits(turn, specs);

    NodeSession session = new NodeSession();
    SessionRegistrar registrar = new SessionRegistrar(session, session, session, clock);
    ToolCallGuard guard =
        new ToolCallGuard(tools, inspectorPort, settingsPort, NOBODY, cancellation);
    AgentEngineTurn engineTurn = new AgentEngineTurn(providerCatalogPort, agentEnginePort,
        session, registrar, guard, output, systemPromptBuilder, cancellation, turnMapper);
    if (engineTurn.drives(turn.provider())) {
      try {
        return run(visit, profile, turn, tools, next -> engineTurn.run(next, specs));
      } finally {
        agentEnginePort.close(visit.sessionId());
      }
    }
    ToolLoop loop = new ToolLoop(session, registrar, chatModelPort, guard, output,
        new ConversationCompactor(session, chatModelPort, contextMeter), systemPromptBuilder,
        cancellation, policy, turnMapper);
    return run(visit, profile, turn, tools, next -> loop.run(next, specs));
  }

  private static String prompt(NodeVisit visit, String choices) {
    String prompt = new PromptTemplate(Objects.requireNonNullElse(visit.node().prompt(), ""))
        .render(visit.values());
    return choices.isEmpty() ? prompt : prompt + """


        When the work is done, call workflow_outcome with the outcome that fits your result, one \
        of: %s. Then write your complete result as the answer.""".formatted(choices);
  }

  private static final String EMPTY_REMINDER = "You ended your turn without a result. "
      + "Continue the task now: use the tools if needed, then write your complete result as "
      + "the answer.";

  private static String reminder(String choices) {
    return """
        You have not chosen an outcome. Call workflow_outcome now with one of: %s. Then write \
        your complete result as the answer.""".formatted(choices);
  }

  /** A model server may cut the beginning of a prompt that is too long without a word. */
  private void requireFits(ToolTurn turn, List<ToolSpec> tools) {
    List<ChatMessage> messages = systemPromptBuilder.requestMessages(
        TurnTools.promptContext(turn, tools, null), List.of());
    messages.add(new ChatMessage(Role.USER, turn.text()));
    ContextUsage usage = contextMeter.measure(messages, turn.provider(), turn.model());
    int used = usage.usedTokens() + tools.stream()
        .mapToInt(tool -> contextMeter.estimateTokens(tool.description() + tool.inputSchema()))
        .sum();
    if (usage.budgetTokens() > 0 && used >= usage.budgetTokens()) {
      throw new WorkflowNodeFailedException(Reason.PROMPT_TOO_LONG, "The prompt of the node takes "
          + "about " + used + " tokens, but the context window of " + turn.model() + " is "
          + usage.budgetTokens());
    }
  }

  private NodeResult run(NodeVisit visit, AgentProfile profile, ToolTurn turn,
      NodeTools tools, Function<ToolTurn, TurnResult> turns) {
    long startedAt = System.nanoTime();
    TurnResult last = turns.apply(turn);
    String answer = last.content();
    int completionTokens = last.completionTokens();
    if (last.status() == TurnStatus.COMPLETED && answer.isBlank()) {
      last = turns.apply(workflowMapper.toToolTurn(visit, profile, EMPTY_REMINDER));
      completionTokens += last.completionTokens();
      answer = last.content();
      if (last.status() == TurnStatus.COMPLETED && answer.isBlank()) {
        throw new WorkflowNodeFailedException(Reason.EMPTY_ANSWER,
            "The agent gave an empty answer, even after a reminder");
      }
    }
    if (last.status() == TurnStatus.COMPLETED && tools.outcome() == null) {
      last = turns.apply(workflowMapper.toToolTurn(visit, profile, reminder(tools.choices())));
      completionTokens += last.completionTokens();
      answer = last.content().isBlank() ? answer : last.content();
    }
    String outcome = outcome(last, turn.model(), tools);
    return new NodeResult(answer, outcome, new TokenUsage(last.promptTokens(), completionTokens),
        Duration.ofNanos(System.nanoTime() - startedAt));
  }

  /** The outcome of a finished visit, {@code null} for a cancelled one. */
  private static @Nullable String outcome(TurnResult last, String model, NodeTools tools) {
    if (last.status() == TurnStatus.CANCELLED) {
      return null;
    }
    if (last.status() == TurnStatus.INTERRUPTED) {
      throw new WorkflowNodeFailedException(Reason.ANSWER_CUT_SHORT,
          "The answer of " + model + " broke off before its end");
    }
    String outcome = tools.outcome();
    if (outcome == null) {
      throw new WorkflowNodeFailedException(Reason.OUTCOME_MISSING,
          "The agent chose no outcome, even after a reminder. Expected one of: "
              + tools.choices());
    }
    return outcome;
  }
}
