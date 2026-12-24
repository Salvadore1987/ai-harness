package dev.localllm.harness.application.mapper;

import java.util.List;
import java.util.Map;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;

/**
 * Converts workflow files into use case results.
 */
@Mapper(imports = PermissionMode.class)
public interface WorkflowApplicationMapper {

  /**
   * Describes a workflow in a list.
   *
   * @param workflow the workflow file
   * @param problems number of broken rules
   * @return the result
   */
  @Mapping(target = "name", source = "workflow.name")
  @Mapping(target = "description", source = "workflow.definition.description")
  WorkflowSummaryResult toSummaryResult(StoredWorkflow workflow, int problems);

  /**
   * Describes a workflow file.
   *
   * @param workflow the workflow file
   * @param agents agents its nodes name, by name
   * @param problems broken rules
   * @return the result
   */
  WorkflowResult toWorkflowResult(StoredWorkflow workflow, Map<String, StoredAgent> agents,
      List<WorkflowProblem> problems);

  /**
   * Describes a written file.
   *
   * @param revision its new revision
   * @param problems broken rules
   * @return the result
   */
  SavedWorkflowResult toSavedResult(String revision, List<WorkflowProblem> problems);

  /**
   * Describes a run in a list.
   *
   * @param run the run
   * @return the result
   */
  @Mapping(target = "runId", source = "id")
  @Mapping(target = "workflowName", source = "definition.name")
  WorkflowRunSummaryResult toRunSummary(WorkflowRun run);

  /**
   * Builds a turn of an agent node: an agent turn without the memory, in the mode {@code auto} or
   * the stricter one of its agent.
   *
   * @param visit the visit of the node
   * @param profile what the node works with
   * @param text message to the agent
   * @return the turn
   */
  @Mapping(target = "provider", source = "profile.provider")
  @Mapping(target = "model", source = "profile.model")
  @Mapping(target = "thinkingEnabled", source = "profile.thinking")
  @Mapping(target = "memoryEnabled", constant = "false")
  @Mapping(target = "knowledgeEnabled", constant = "false")
  @Mapping(target = "userText", constant = "")
  @Mapping(target = "agentAutostart", constant = "false")
  @Mapping(target = "mode", constant = "AGENT")
  @Mapping(target = "permissionMode",
      expression = "java(PermissionMode.AUTO.stricter(profile.permissionMode()))")
  @Mapping(target = "profile", source = "profile")
  ToolTurn toToolTurn(NodeVisit visit, AgentProfile profile, String text);

  /**
   * Converts the provider name of a workflow file.
   *
   * @param provider name of the provider
   * @return its id
   */
  default ProviderId toProviderId(String provider) {
    return new ProviderId(provider);
  }
}
