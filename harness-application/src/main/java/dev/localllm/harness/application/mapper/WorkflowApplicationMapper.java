package dev.localllm.harness.application.mapper;

import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.result.SavedWorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowProblem;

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
}
