package dev.localllm.harness.application.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.AgentSeat;
import dev.localllm.harness.application.model.AgentTree;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs one visit of an agent node of a workflow as an ordinary agent turn (ADR-014) of
 * {@link AgentTurns}.
 *
 * <p>Every visit gets its own history in memory, tools and guard. It runs in the mode
 * {@code auto}, or in the stricter one of its agent; a call that would need the consent of the
 * user is refused without a question. An agent with several outcomes chooses one with
 * {@code workflow_outcome} and is reminded once if it did not. An agent that ends
 * its turn with an empty answer is reminded once to finish the task: an empty result would pass
 * on as success and send the run round its loop for nothing.
 *
 * <p>An agent of the library may call other agents; every visit has its own {@link AgentTree}. A
 * node that names its model itself may not.
 */
public class NodeExecutor {

  /** Nobody is asked, so the guard tells the model that the call needs the consent of the user. */
  private static final ApprovalPort NOBODY = request -> CompletableFuture.failedFuture(
      new IllegalStateException("A workflow node asks no questions"));

  private final AgentTurns agentTurns;
  private final RunSubAgentService subAgents;
  private final AgentParallelLimit limit;
  private final ToolExecutorPort toolExecutorPort;
  private final ToolCallInspectorPort inspectorPort;
  private final WorkflowApplicationMapper workflowMapper;
  private final AgentApplicationMapper agentMapper;

  /**
   * Creates the executor.
   *
   * @param agentTurns runs the turns of a node
   * @param subAgents runs the agents that the agent of a node calls
   * @param limit how many agents of one visit work at a time
   * @param toolExecutorPort all registered tools
   * @param inspectorPort reads the chosen outcome
   * @param workflowMapper builds the first turn of a node
   * @param agentMapper builds the profile of a node
   */
  public NodeExecutor(
      AgentTurns agentTurns,
      RunSubAgentService subAgents,
      AgentParallelLimit limit,
      ToolExecutorPort toolExecutorPort,
      ToolCallInspectorPort inspectorPort,
      WorkflowApplicationMapper workflowMapper,
      AgentApplicationMapper agentMapper) {
    this.agentTurns = agentTurns;
    this.subAgents = subAgents;
    this.limit = limit;
    this.toolExecutorPort = toolExecutorPort;
    this.inspectorPort = inspectorPort;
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
    AgentSeat seat = new AgentSeat(new AgentTree(limit.get()));
    AgentDefinition agent = visit.agent();
    try (AgentPlace place = new AgentPlace(
        seat, agent == null ? "" : agent.name(), null, output, cancellation)) {
      place.goOn();
      RunSubAgentService called = subAgents.forNode(NOBODY, output, cancellation, place);
      List<ToolSpec> specs = new ArrayList<>(tools.available());
      specs.addAll(agentTurns.memoryTools(turn, toolExecutorPort.available()));
      if (agent != null) {
        called.tool(visit.workingDirectory()).ifPresent(specs::add);
      }
      checkSize(turn, specs);
      try (AgentTurns.Session session = agentTurns.open(specs, tools, NOBODY, output,
          cancellation, new NodeSession(), called, place)) {
        return run(turn, tools, session);
      }
    }
  }

  private void checkSize(ToolTurn turn, List<ToolSpec> specs) {
    agentTurns.tooLong(turn, specs).ifPresent(size -> {
      throw new WorkflowNodeFailedException(
          Reason.PROMPT_TOO_LONG, "The prompt of the node takes " + size);
    });
  }

  private static String prompt(NodeVisit visit, String choices) {
    String prompt = new PromptTemplate(Objects.requireNonNullElse(visit.node().prompt(), ""))
        .render(visit.values());
    return choices.isEmpty() ? prompt : prompt + """


        When the work is done, call workflow_outcome with the outcome that fits your result, one \
        of: %s. Then write your complete result as the answer.""".formatted(choices);
  }

  private static String reminder(String choices) {
    return """
        You have not chosen an outcome. Call workflow_outcome now with one of: %s. Then write \
        your complete result as the answer.""".formatted(choices);
  }

  private NodeResult run(ToolTurn turn, NodeTools tools, AgentTurns.Session session) {
    long startedAt = System.nanoTime();
    TurnResult last = session.runToAnswer(turn);
    String answer = last.content();
    if (last.status() == TurnStatus.COMPLETED && answer.isBlank()) {
      throw new WorkflowNodeFailedException(Reason.EMPTY_ANSWER,
          "The agent gave an empty answer, even after a reminder");
    }
    if (last.status() == TurnStatus.COMPLETED && tools.outcome() == null) {
      last = session.remind(turn, reminder(tools.choices()));
      answer = last.content().isBlank() ? answer : last.content();
    }
    String outcome = outcome(last, turn.model(), tools);
    return new NodeResult(answer, outcome,
        new TokenUsage(last.promptTokens(), session.completionTokens()),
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
