package dev.localllm.harness.application.service;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.AgentTask;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.ApprovalPort;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;
import dev.localllm.harness.application.port.out.ToolCallInspectorPort;
import dev.localllm.harness.application.port.out.ToolExecutorPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs the agent of an {@code agent_run} call in a session of its own, which no list shows. It
 * sees only the task, gets every tool but those of the chat and works in the stricter of the mode
 * of the caller and its own. Whatever goes wrong is the result of the call, so the turn of the
 * caller goes on. The work of the agent is recorded for the chat.
 */
public class RunSubAgentService implements RunSubAgentUseCase {

  private static final String CANCELLED = "Cancelled by the user";

  private final SubAgentTool subAgentTool;
  private final AgentTurns agentTurns;
  private final ModelCatalogPort modelCatalogPort;
  private final ToolExecutorPort toolExecutorPort;
  private final ToolCallInspectorPort inspectorPort;
  private final ApprovalPort approvalPort;
  private final AgentEnginePort agentEnginePort;
  private final TurnOutputPort turnOutputPort;
  private final TurnCancellation cancellation;
  private final SubAgentRecordPort recordPort;
  private final AgentApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param subAgentTool tells which agents a session can use
   * @param agentTurns runs the turns of the agent
   * @param modelCatalogPort tells what the model of the agent can do
   * @param toolExecutorPort all registered tools
   * @param inspectorPort reads the arguments of the call
   * @param approvalPort asks the user
   * @param agentEnginePort engines whose turn a cancellation interrupts
   * @param turnOutputPort presentation of the chat
   * @param cancellation cancellation of the turn of the chat
   * @param recordPort stores what the agent did
   * @param mapper builds the turn of the agent
   */
  public RunSubAgentService(
      SubAgentTool subAgentTool,
      AgentTurns agentTurns,
      ModelCatalogPort modelCatalogPort,
      ToolExecutorPort toolExecutorPort,
      ToolCallInspectorPort inspectorPort,
      ApprovalPort approvalPort,
      AgentEnginePort agentEnginePort,
      TurnOutputPort turnOutputPort,
      TurnCancellation cancellation,
      SubAgentRecordPort recordPort,
      AgentApplicationMapper mapper) {
    this.subAgentTool = subAgentTool;
    this.agentTurns = agentTurns;
    this.modelCatalogPort = modelCatalogPort;
    this.toolExecutorPort = toolExecutorPort;
    this.inspectorPort = inspectorPort;
    this.approvalPort = approvalPort;
    this.agentEnginePort = agentEnginePort;
    this.turnOutputPort = turnOutputPort;
    this.cancellation = cancellation;
    this.recordPort = recordPort;
    this.mapper = mapper;
  }

  @Override
  public boolean canRun(RunSubAgentCommand command) {
    return inspectorPort.agentTask(command.call())
        .filter(task -> subAgentTool.usable(command.workingDirectory()).stream()
            .anyMatch(agent -> agent.name().equals(task.agent())))
        .isPresent();
  }

  @Override
  public ToolResult execute(RunSubAgentCommand command) {
    ToolCall call = command.call();
    AgentTask task = inspectorPort.agentTask(call).orElse(null);
    if (task == null) {
      return ToolResult.rejected(call, "agent_run needs the arguments agent and task");
    }
    List<AgentDefinition> agents = subAgentTool.usable(command.workingDirectory());
    AgentDefinition agent = agents.stream()
        .filter(usable -> usable.name().equals(task.agent())).findFirst().orElse(null);
    if (agent == null) {
      return ToolResult.rejected(call, "There is no agent " + task.agent()
          + " or its file has mistakes. Available agents: "
          + agents.stream().map(AgentDefinition::name).collect(Collectors.joining(", ")));
    }
    SessionId sessionId = SessionId.newId();
    TurnCancellation own =
        cancellation.forSubAgent(() -> agentEnginePort.cancel(sessionId));
    try {
      return run(command, agent, mapper.toToolTurn(
          command, sessionId, mapper.toProfile(agent), task.task()), own);
    } catch (RuntimeException e) {
      return ToolResult.rejected(call, own.isRequested() ? CANCELLED
          : "The agent " + agent.name() + " failed: " + Objects.toString(e.getMessage(), "")
              .strip());
    } finally {
      cancellation.release(own);
    }
  }

  private ToolResult run(RunSubAgentCommand command, AgentDefinition agent, ToolTurn turn,
      TurnCancellation own) {
    long startedAt = System.nanoTime();
    List<ToolSpec> tools = NodeTools.forAgent(toolExecutorPort.available());
    String refusal = refusal(Objects.requireNonNull(turn.profile()), turn, tools);
    if (refusal != null) {
      return ToolResult.rejected(command.call(), refusal);
    }
    SubAgentCall subAgent = new SubAgentCall(command.call().id(), null, agent.name());
    // The client knows the session of the chat, not that of the agent.
    ApprovalPort approvals = request -> approvalPort.request(new ApprovalRequest(
        command.sessionId(), request.workingDirectory(), request.call(), request.reason(),
        request.alwaysRule(), subAgent));
    TurnOutputPort output =
        turnOutputPort.subAgent(subAgent).orElse(SilentTurnOutput.INSTANCE);
    try (WriteAccess writing = new WriteAccess(command.tree(), agent.name(), output, own);
        AgentTurns.Session session =
            agentTurns.open(tools, toolExecutorPort, approvals, output, own,
                new SubAgentSession(recordPort, command.sessionId(), command.call().id()),
                writing)) {
      TurnResult last = session.runToAnswer(turn);
      return result(command.call(), agent.name(), last, session.completionTokens(),
          Duration.ofNanos(System.nanoTime() - startedAt));
    }
  }

  /** Why the agent cannot start, {@code null} if it can. */
  private @Nullable String refusal(AgentProfile profile, ToolTurn turn, List<ToolSpec> tools) {
    Optional<Boolean> callsTools = modelCatalogPort
        .findModel(new ProviderId(profile.provider()), profile.model())
        .map(model -> model.capabilities().contains(ModelCapability.TOOLS));
    if (callsTools.isEmpty()) {
      return "The provider " + profile.provider() + " has no model " + profile.model()
          + " of the agent";
    }
    if (!callsTools.get()) {
      return "The model " + profile.model() + " of the agent cannot call tools";
    }
    return agentTurns.tooLong(turn, tools)
        .map(size -> "The prompt of the agent takes " + size).orElse(null);
  }

  private static ToolResult result(ToolCall call, String agent, TurnResult last,
      int completionTokens, Duration elapsed) {
    if (last.status() == TurnStatus.CANCELLED) {
      return ToolResult.rejected(call, CANCELLED);
    }
    if (last.status() == TurnStatus.INTERRUPTED) {
      return ToolResult.rejected(call, "The answer of the agent " + agent
          + " broke off before its end:\n" + last.content());
    }
    if (last.content().isBlank()) {
      return ToolResult.rejected(call,
          "The agent " + agent + " gave an empty answer, even after a reminder");
    }
    return new ToolResult(call.id(), call.name(), last.content() + "\n\n[" + agent + ": "
        + last.promptTokens() + " prompt tokens, " + completionTokens + " completion tokens, "
        + elapsed.toSeconds() + " s]", false, false, elapsed);
  }
}
