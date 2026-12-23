package dev.localllm.harness.application.mapper;

import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;

/**
 * Converts workflow files into use case results.
 */
@Mapper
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
   * @param problems broken rules
   * @return the result
   */
  WorkflowResult toWorkflowResult(StoredWorkflow workflow, List<WorkflowProblem> problems);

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
   * Builds the profile of a node that names its model itself.
   *
   * @param node the agent node of a valid workflow
   * @return the profile, without a role and skills
   */
  @Mapping(target = "skills", expression = "java(List.of())")
  @Mapping(target = "role", ignore = true)
  @Mapping(target = "agent", ignore = true)
  @Mapping(target = "permissionMode", ignore = true)
  @Mapping(target = "memory", ignore = true)
  AgentProfile toProfile(WorkflowNode node);

  /**
   * Builds a turn of an agent node: an agent turn in the mode {@code auto} without the memory.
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
  @Mapping(target = "mode", constant = "AGENT")
  @Mapping(target = "permissionMode", constant = "AUTO")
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
