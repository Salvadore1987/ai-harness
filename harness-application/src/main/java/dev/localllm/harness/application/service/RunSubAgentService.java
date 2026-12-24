package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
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
 * caller goes on.
 *
 * <p>The agent gets {@code agent_run} itself until the limit of the depth. An instance runs the
 * agents of one caller: the bean those of the chat, whose work is recorded; for the callers below
 * it and for the workflow nodes there are instances of their own.
 */
public class RunSubAgentService implements RunSubAgentUseCase {

  /** Largest limit of the depth. */
  public static final int MAX_DEPTH = 5;

  private static final String CANCELLED = "Cancelled by the user";

  private final SubAgentTool subAgentTool;
  private final AgentTurns agentTurns;
  private final ModelCatalogPort modelCatalogPort;
  private final ToolExecutorPort toolExecutorPort;
  private final ToolCallInspectorPort inspectorPort;
  private final AgentEnginePort agentEnginePort;
  private final AgentApplicationMapper mapper;
  private final int maxDepth;
  private final Caller caller;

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
   * @param maxDepth levels of agents below the chat, from 1 to {@link #MAX_DEPTH}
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
      AgentApplicationMapper mapper,
      int maxDepth) {
    this.subAgentTool = subAgentTool;
    this.agentTurns = agentTurns;
    this.modelCatalogPort = modelCatalogPort;
    this.toolExecutorPort = toolExecutorPort;
    this.inspectorPort = inspectorPort;
    this.agentEnginePort = agentEnginePort;
    this.mapper = mapper;
    this.maxDepth = maxDepth;
    this.caller = new Caller(0, null, null, approvalPort, turnOutputPort, cancellation,
        (chat, callId) -> new SubAgentSession(recordPort, chat, callId));
  }

  private RunSubAgentService(RunSubAgentService shared, Caller caller) {
    this.subAgentTool = shared.subAgentTool;
    this.agentTurns = shared.agentTurns;
    this.modelCatalogPort = shared.modelCatalogPort;
    this.toolExecutorPort = shared.toolExecutorPort;
    this.inspectorPort = shared.inspectorPort;
    this.agentEnginePort = shared.agentEnginePort;
    this.mapper = shared.mapper;
    this.maxDepth = shared.maxDepth;
    this.caller = caller;
  }

  /**
   * Runs the agents that the agent of a workflow node calls. Their work is not recorded: the feed
   * of the run keeps it.
   *
   * @param approvals answers the questions of a node
   * @param output presentation of the visit
   * @param cancellation cancellation of the visit
   * @param place place of the agent of the node
   * @return the runner of this visit
   */
  RunSubAgentService forNode(ApprovalPort approvals, TurnOutputPort output,
      TurnCancellation cancellation, AgentPlace place) {
    return new RunSubAgentService(this, new Caller(1, null, place, approvals, output,
        cancellation, (ignored, callId) -> new NodeSession()));
  }

  /**
   * Describes {@code agent_run} to the caller of this instance.
   *
   * @param workingDirectory directory of the session
   * @return the tool; empty at the limit of the depth or without agents to run
   */
  Optional<ToolSpec> tool(Path workingDirectory) {
    return tool(caller.level(), workingDirectory);
  }

  private Optional<ToolSpec> tool(int level, Path workingDirectory) {
    return level < maxDepth ? subAgentTool.spec(workingDirectory) : Optional.empty();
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
        caller.cancellation().forSubAgent(() -> agentEnginePort.cancel(sessionId));
    try {
      return run(command, agent, mapper.toToolTurn(
          command, sessionId, mapper.toProfile(agent), task.task()), own);
    } catch (RuntimeException e) {
      return ToolResult.rejected(call, own.isRequested() ? CANCELLED
          : "The agent " + agent.name() + " failed: " + Objects.toString(e.getMessage(), "")
              .strip());
    } finally {
      caller.cancellation().release(own);
    }
  }

  private ToolResult run(RunSubAgentCommand command, AgentDefinition agent, ToolTurn turn,
      TurnCancellation own) {
    long startedAt = System.nanoTime();
    List<ToolSpec> registered = toolExecutorPort.available();
    List<ToolSpec> tools = NodeTools.forAgent(registered);
    tools.addAll(agentTurns.memoryTools(turn, registered));
    int level = caller.level() + 1;
    tool(level, turn.workingDirectory()).ifPresent(tools::add);
    String refusal = refusal(Objects.requireNonNull(turn.profile()), turn, tools);
    if (refusal != null) {
      return ToolResult.rejected(command.call(), refusal);
    }
    SubAgentCall by = caller.call();
    SubAgentCall subAgent = new SubAgentCall(
        command.call().id(), by == null ? null : by.id(), agent.name());
    // The client knows the session of the chat, not that of the agent. A question of an agent
    // further down passes here too and keeps its name.
    ApprovalPort approvals = request -> caller.approvals().request(new ApprovalRequest(
        command.sessionId(), request.workingDirectory(), request.call(), request.reason(),
        request.alwaysRule(), Objects.requireNonNullElse(request.agent(), subAgent)));
    TurnOutputPort output =
        caller.output().subAgent(subAgent).orElse(SilentTurnOutput.INSTANCE);
    try (AgentPlace place =
            new AgentPlace(command.seat(), agent.name(), caller.place(), output, own);
        AgentTurns.Session session = agentTurns.open(tools, toolExecutorPort, approvals, output,
            own, caller.sessions().apply(command.sessionId(), command.call().id()),
            new RunSubAgentService(this, new Caller(level, subAgent, place, approvals, output, own,
                // All records belong to the chat, whichever agent makes the call.
                (ignored, callId) -> caller.sessions().apply(command.sessionId(), callId))),
            place)) {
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

  /**
   * Whose calls an instance runs.
   *
   * @param level 0 for the chat, 1 for the agents it calls and for those of the workflow nodes
   * @param call call that runs the caller, {@code null} for the chat and a node
   * @param place place of the caller, {@code null} for the chat
   * @param approvals asks the user
   * @param output presentation of the caller
   * @param cancellation cancellation of the caller
   * @param sessions opens the session of an agent by the session of the caller and the call id
   */
  private record Caller(int level, @Nullable SubAgentCall call, @Nullable AgentPlace place,
      ApprovalPort approvals, TurnOutputPort output, TurnCancellation cancellation,
      BiFunction<SessionId, String, NodeSession> sessions) {
  }
}
