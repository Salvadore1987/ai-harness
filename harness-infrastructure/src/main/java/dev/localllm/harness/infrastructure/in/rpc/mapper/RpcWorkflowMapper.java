package dev.localllm.harness.infrastructure.in.rpc.mapper;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.CancelWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.dto.command.DeleteWorkflowCommand;
import dev.localllm.harness.application.dto.command.DeleteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.SaveWorkflowCommand;
import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.query.GetWorkflowCriteria;
import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowRunsCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowsCriteria;
import dev.localllm.harness.application.dto.query.ValidateWorkflowCriteria;
import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowRunResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowPosition;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolCallDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeFailureDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeStateDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowPositionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowProblemDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunEventParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunGetResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunStartResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSavedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowToolResultDto;
import dev.localllm.harness.infrastructure.in.shared.WorkflowProblemTexts;
import dev.localllm.harness.infrastructure.out.tools.EditDiff;

/**
 * Converts the params and results of {@code workflow.*} and the notifications of runs. A workflow
 * travels in the shape of its file; enumerations go over the wire in lower case.
 */
@Mapper(imports = {EditDiff.class, List.class, Map.class})
public interface RpcWorkflowMapper {

  /**
   * Criteria of {@code workflow.list}.
   *
   * @param workingDirectory project directory
   * @return criteria
   */
  default ListWorkflowsCriteria toListCriteria(Path workingDirectory) {
    return new ListWorkflowsCriteria(workingDirectory);
  }

  /**
   * Criteria of {@code workflow.get}.
   *
   * @param name workflow name
   * @param scope where its file lives
   * @param workingDirectory project directory
   * @return criteria
   */
  GetWorkflowCriteria toGetCriteria(String name, WorkflowScope scope, Path workingDirectory);

  /**
   * Criteria of {@code workflow.validate}.
   *
   * @param definition the workflow
   * @param workingDirectory project directory, {@code null} for the global agents only
   * @return criteria
   */
  @Mapping(target = "definition", source = "definition")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  ValidateWorkflowCriteria toValidateCriteria(
      WorkflowDefinition definition, @Nullable Path workingDirectory);

  /**
   * Command of {@code workflow.save}.
   *
   * @param definition the workflow
   * @param scope where its file lives
   * @param workingDirectory project directory
   * @param revision revision the editor opened
   * @return command
   */
  SaveWorkflowCommand toSaveCommand(WorkflowDefinition definition, WorkflowScope scope,
      Path workingDirectory, @Nullable String revision);

  /**
   * Command of {@code workflow.delete}.
   *
   * @param name workflow name
   * @param scope where its file lives
   * @param workingDirectory project directory
   * @return command
   */
  DeleteWorkflowCommand toDeleteCommand(String name, WorkflowScope scope, Path workingDirectory);

  /**
   * Command of {@code workflow.run.start}.
   *
   * @param name workflow name
   * @param workingDirectory directory the agents work in
   * @param input task of the run
   * @return command
   */
  StartWorkflowRunCommand toStartCommand(String name, Path workingDirectory, String input);

  /**
   * Command of {@code workflow.run.decide}.
   *
   * @param runId the run
   * @param node the waiting decision
   * @param outcome the chosen outcome
   * @param comment what the next nodes should know
   * @return command
   */
  DecideWorkflowNodeCommand toDecideCommand(WorkflowRunId runId, String node, String outcome,
      String comment);

  /**
   * Command of {@code workflow.run.resume}.
   *
   * @param runId the run
   * @param reload whether to take the workflow file as it is now
   * @return command
   */
  ResumeWorkflowRunCommand toResumeCommand(WorkflowRunId runId, boolean reload);

  /**
   * Command that executes a prepared run.
   *
   * @param runId the run
   * @return command
   */
  ExecuteWorkflowRunCommand toExecuteCommand(WorkflowRunId runId);

  /**
   * Command of {@code workflow.run.cancel}.
   *
   * @param runId the run
   * @return command
   */
  CancelWorkflowRunCommand toCancelCommand(WorkflowRunId runId);

  /**
   * Command of {@code workflow.run.delete}.
   *
   * @param runId the run
   * @return command
   */
  DeleteWorkflowRunCommand toDeleteRunCommand(WorkflowRunId runId);

  /**
   * Criteria of {@code workflow.run.get}.
   *
   * @param runId the run
   * @return criteria
   */
  GetWorkflowRunCriteria toGetRunCriteria(WorkflowRunId runId);

  /**
   * Criteria of {@code workflow.run.list}.
   *
   * @param workingDirectory directory of the runs
   * @return criteria
   */
  default ListWorkflowRunsCriteria toListRunsCriteria(Path workingDirectory) {
    return new ListWorkflowRunsCriteria(workingDirectory);
  }

  /**
   * Reads a workflow; missing nodes read as none.
   *
   * @param dto the workflow of the client
   * @return the workflow
   */
  @Mapping(target = "nodes", source = "nodes", defaultExpression = "java(Map.of())")
  WorkflowDefinition toDefinition(WorkflowDefinitionDto dto);

  /**
   * Reads a node; missing tools and outcomes read as none.
   *
   * @param dto the node of the client
   * @return the node
   */
  @Mapping(target = "thinking", source = "thinking", defaultValue = "false")
  @Mapping(target = "tools", source = "tools", defaultExpression = "java(List.of())")
  @Mapping(target = "outcomes", source = "outcomes", defaultExpression = "java(Map.of())")
  WorkflowNode toNode(WorkflowNodeDto dto);

  /**
   * Reads a place on the canvas.
   *
   * @param dto the place
   * @return the place
   */
  WorkflowPosition toPosition(WorkflowPositionDto dto);

  /**
   * Builds a workflow for the client.
   *
   * @param definition the workflow
   * @return its shape on the wire
   */
  WorkflowDefinitionDto toDefinitionDto(WorkflowDefinition definition);

  /**
   * Builds a node for the client.
   *
   * @param node the node
   * @return its shape on the wire
   */
  WorkflowNodeDto toNodeDto(WorkflowNode node);

  /**
   * Result of {@code workflow.list}.
   *
   * @param workflows the workflows
   * @return result
   */
  default WorkflowListResult toListResult(List<WorkflowSummaryResult> workflows) {
    return new WorkflowListResult(toSummaryDtos(workflows));
  }

  /**
   * Workflows of {@code workflow.list}.
   *
   * @param workflows the workflows
   * @return their summaries
   */
  List<WorkflowSummaryDto> toSummaryDtos(List<WorkflowSummaryResult> workflows);

  /**
   * A workflow of {@code workflow.list}.
   *
   * @param workflow the workflow
   * @return its summary
   */
  WorkflowSummaryDto toSummaryDto(WorkflowSummaryResult workflow);

  /**
   * Result of {@code workflow.get}.
   *
   * @param workflow the workflow
   * @return result
   */
  WorkflowDto toWorkflowDto(WorkflowResult workflow);

  /**
   * Result of {@code workflow.save}.
   *
   * @param saved the saved workflow
   * @return result
   */
  WorkflowSavedResult toSavedResult(SavedWorkflowResult saved);

  /**
   * Result of {@code workflow.run.start}.
   *
   * @param started the new run
   * @return result
   */
  WorkflowRunStartResult toStartResult(StartedWorkflowRunResult started);

  /**
   * Problems of a workflow.
   *
   * @param problems the problems
   * @return the problems with their descriptions
   */
  List<WorkflowProblemDto> toProblemDtos(List<WorkflowProblem> problems);

  /**
   * A problem of a workflow with its description.
   *
   * @param problem the problem
   * @return the problem on the wire
   */
  default WorkflowProblemDto toProblemDto(WorkflowProblem problem) {
    return new WorkflowProblemDto(problem.kind().name().toLowerCase(Locale.ROOT), problem.node(),
        problem.detail(), WorkflowProblemTexts.explain(problem));
  }

  /**
   * Result of {@code workflow.run.list}.
   *
   * @param runs the runs
   * @return result
   */
  default WorkflowRunListResult toRunListResult(List<WorkflowRunSummaryResult> runs) {
    return new WorkflowRunListResult(toRunSummaryDtos(runs));
  }

  /**
   * Runs of {@code workflow.run.list}.
   *
   * @param runs the runs
   * @return their summaries
   */
  List<WorkflowRunSummaryDto> toRunSummaryDtos(List<WorkflowRunSummaryResult> runs);

  /**
   * A run of {@code workflow.run.list}.
   *
   * @param run the run
   * @return its summary
   */
  WorkflowRunSummaryDto toRunSummaryDto(WorkflowRunSummaryResult run);

  /**
   * Result of {@code workflow.run.get}.
   *
   * @param result the snapshot and the feed
   * @param agentsShown whether the client can show the work of called agents
   * @return result
   */
  default WorkflowRunGetResult toRunGetResult(WorkflowRunResult result, boolean agentsShown) {
    WorkflowRunId id = result.run().id();
    return new WorkflowRunGetResult(toRunDto(result.run()),
        result.events().stream().filter(event -> agentsShown || event.subAgent() == null)
            .map(event -> toRunEvent(id, event)).toList());
  }

  /**
   * Snapshot of a run.
   *
   * @param run the run
   * @return the snapshot on the wire
   */
  @Mapping(target = "runId", source = "id")
  @Mapping(target = "workflowName", source = "definition.name")
  @Mapping(target = "cwd", source = "workingDirectory")
  // A run started before the scope was kept has none.
  @Mapping(target = "scope",
      expression = "java(run.scope() == null ? null : toWireName(run.scope()))")
  WorkflowRunDto toRunDto(WorkflowRun run);

  /**
   * Revision of the copy of an agent.
   *
   * @param agent the copy
   * @return its revision
   */
  default String toRevision(StoredAgent agent) {
    return agent.revision();
  }

  /**
   * Params of {@code workflow.run.changed}.
   *
   * @param run the stored snapshot
   * @param nodeId the node whose state changed, {@code null} if only the run did
   * @return params
   */
  @Mapping(target = "runId", source = "run.id")
  @Mapping(target = "status", source = "run.status")
  @Mapping(target = "nodeId", source = "nodeId")
  @Mapping(target = "active", source = "run.active")
  @Mapping(target = "nodes", source = "run.nodes")
  @Mapping(target = "result", source = "run.result")
  WorkflowRunChangedParams toRunChanged(WorkflowRun run, @Nullable String nodeId);

  /**
   * States of the entered nodes.
   *
   * @param nodes states by id
   * @return the states on the wire, in the same order
   */
  Map<String, WorkflowNodeStateDto> toNodeStateDtos(Map<String, NodeState> nodes);

  /**
   * State of a node.
   *
   * @param state the state
   * @return the state on the wire
   */
  @Mapping(target = "promptTokens", source = "usage.promptTokens")
  @Mapping(target = "completionTokens", source = "usage.completionTokens")
  @Mapping(target = "durationMs", source = "elapsed")
  WorkflowNodeStateDto toNodeStateDto(NodeState state);

  /**
   * Why a visit failed.
   *
   * @param failure the failure
   * @return the failure on the wire
   */
  WorkflowNodeFailureDto toFailureDto(NodeFailure failure);

  /**
   * Params of {@code workflow.run.event}.
   *
   * @param runId the run
   * @param event what the agent did
   * @return params
   */
  @Mapping(target = "runId", source = "runId")
  @Mapping(target = "nodeId", source = "event.node")
  @Mapping(target = "visit", source = "event.visit")
  @Mapping(target = "kind", source = "event.kind")
  @Mapping(target = "text", expression = "java(isWaiting(event) ? null : event.text())")
  @Mapping(target = "toolCall", source = "event.call")
  @Mapping(target = "toolResult", source = "event.result")
  @Mapping(target = "failure", source = "event.failure")
  @Mapping(target = "writer", expression = "java(isWaiting(event) ? event.text() : null)")
  @Mapping(target = "subagentId", source = "event.subAgent.id")
  @Mapping(target = "parentSubagentId", source = "event.subAgent.parentId")
  @Mapping(target = "agent", source = "event.subAgent.agent")
  WorkflowRunEventParams toRunEvent(WorkflowRunId runId, NodeEvent event);

  /**
   * Tells whether the text of an event is the name of the agent another one waits for.
   *
   * @param event what the agent did
   * @return whether it is
   */
  default boolean isWaiting(NodeEvent event) {
    return event.kind() == NodeEvent.Kind.AGENT_WAITING;
  }

  /**
   * Wire name of a kind of event.
   *
   * @param kind what happened
   * @return name in camel case
   */
  default String toWireName(NodeEvent.Kind kind) {
    return switch (kind) {
      case THINKING -> "thinking";
      case CONTENT -> "content";
      case TOOL_CALL -> "toolCall";
      case TOOL_RESULT -> "toolResult";
      case FAILURE -> "failure";
      case AGENT_WAITING -> "agentWaiting";
    };
  }

  /**
   * A tool call of an agent.
   *
   * @param call the call
   * @return the call on the wire
   */
  @Mapping(target = "callId", source = "id")
  @Mapping(target = "arguments", source = "argumentsJson")
  ToolCallDto toToolCallDto(ToolCall call);

  /**
   * The end of a tool call; the output of a successful {@code edit_file} is split into its
   * headline and the diff.
   *
   * @param result the end of the call
   * @return the end on the wire
   */
  @Mapping(target = "name", source = "toolName")
  @Mapping(target = "ok", expression = "java(!result.error())")
  @Mapping(target = "output", expression =
      "java(EditDiff.isDiff(result) ? EditDiff.headline(result) : result.output())")
  @Mapping(target = "durationMs", expression = "java(result.duration().toMillis())")
  @Mapping(target = "diff", expression = "java(EditDiff.diff(result))")
  WorkflowToolResultDto toToolResultDto(ToolResult result);

  /**
   * Reads the id of a run.
   *
   * @param runId id from the client
   * @return the id
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent or not
   *     an id
   */
  default WorkflowRunId toRunId(@Nullable String runId) {
    try {
      return new WorkflowRunId(UUID.fromString(RpcParams.required(runId, "runId")));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неверный runId: " + runId, null);
    }
  }

  /**
   * Reads a scope.
   *
   * @param scope {@code global} or {@code project}
   * @return the scope
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent or
   *     unknown
   */
  default WorkflowScope toScope(@Nullable String scope) {
    return read(WorkflowScope.class, RpcParams.required(scope, "scope"), "scope");
  }

  /**
   * Reads the type of a node.
   *
   * @param type {@code agent}, {@code decision} or {@code join}
   * @return the type
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent or
   *     unknown
   */
  default WorkflowNodeType toNodeType(@Nullable String type) {
    return read(WorkflowNodeType.class, RpcParams.required(type, "type"), "type");
  }

  /**
   * Wire name of a scope.
   *
   * @param scope scope
   * @return lower-case name
   */
  default String toWireName(WorkflowScope scope) {
    return scope.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of a type of node.
   *
   * @param type type
   * @return lower-case name
   */
  default String toWireName(WorkflowNodeType type) {
    return type.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of the state of a run.
   *
   * @param status state
   * @return lower-case name
   */
  default String toWireName(WorkflowRunStatus status) {
    return status.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of the state of a node.
   *
   * @param status state
   * @return lower-case name
   */
  default String toWireName(NodeStatus status) {
    return status.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Wire name of the reason of a failure.
   *
   * @param reason reason
   * @return lower-case name
   */
  default String toWireName(Reason reason) {
    return reason.name().toLowerCase(Locale.ROOT);
  }

  /**
   * Id of a run as text.
   *
   * @param id the id
   * @return text
   */
  default String toText(WorkflowRunId id) {
    return id.toString();
  }

  /**
   * Path as text.
   *
   * @param path path
   * @return text
   */
  default String toText(Path path) {
    return path.toString();
  }

  /**
   * Instant as ISO-8601 text.
   *
   * @param instant instant, {@code null} for a run that has not finished
   * @return text, {@code null} for none
   */
  default @Nullable String toText(@Nullable Instant instant) {
    return instant == null ? null : instant.toString();
  }

  /**
   * Duration in milliseconds.
   *
   * @param duration duration, {@code null} for a node that has not worked
   * @return milliseconds, {@code null} for none
   */
  default @Nullable Long toMillis(@Nullable Duration duration) {
    return duration == null ? null : duration.toMillis();
  }

  private static <E extends Enum<E>> E read(Class<E> type, String name, String param) {
    try {
      return Enum.valueOf(type, name.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неизвестное значение " + param + ": " + name, null);
    }
  }
}
