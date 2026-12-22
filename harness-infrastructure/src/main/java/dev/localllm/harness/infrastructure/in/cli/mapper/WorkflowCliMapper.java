package dev.localllm.harness.infrastructure.in.cli.mapper;

import java.nio.file.Path;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.CancelWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.query.GetWorkflowCriteria;
import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowRunsCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowsCriteria;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Builds the workflow commands and queries from the command line.
 */
@Mapper
public interface WorkflowCliMapper {

  /**
   * Asks for the workflows a directory sees. Written by hand: MapStruct takes a lone
   * {@link Path} for a collection.
   *
   * @param workingDirectory working directory
   * @return criteria
   */
  default ListWorkflowsCriteria toListCriteria(Path workingDirectory) {
    return new ListWorkflowsCriteria(workingDirectory);
  }

  /**
   * Asks for the runs of a directory. Written by hand for the same reason.
   *
   * @param workingDirectory working directory
   * @return criteria
   */
  default ListWorkflowRunsCriteria toListRunsCriteria(Path workingDirectory) {
    return new ListWorkflowRunsCriteria(workingDirectory);
  }

  /**
   * Asks for a workflow file.
   *
   * @param name workflow name
   * @param scope where the file lives
   * @param workingDirectory working directory
   * @return criteria
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "scope", source = "scope")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  GetWorkflowCriteria toGetCriteria(String name, WorkflowScope scope, Path workingDirectory);

  /**
   * Builds the command that prepares a run.
   *
   * @param name workflow name
   * @param workingDirectory working directory
   * @param input task of the run
   * @return start command
   */
  @Mapping(target = "name", source = "name")
  @Mapping(target = "workingDirectory", source = "workingDirectory")
  @Mapping(target = "input", source = "input")
  StartWorkflowRunCommand toStartCommand(String name, Path workingDirectory, String input);

  /**
   * Builds the command that runs the nodes of a prepared run.
   *
   * @param runId the run
   * @return execute command
   */
  @Mapping(target = "runId", source = "runId")
  ExecuteWorkflowRunCommand toExecuteCommand(WorkflowRunId runId);

  /**
   * Builds the command that prepares a stopped run to go on.
   *
   * @param runId the run
   * @param reload whether to take the workflow file as it is now
   * @return resume command
   */
  ResumeWorkflowRunCommand toResumeCommand(WorkflowRunId runId, boolean reload);

  /**
   * Builds the command that cancels a run.
   *
   * @param runId the run
   * @return cancel command
   */
  @Mapping(target = "runId", source = "runId")
  CancelWorkflowRunCommand toCancelCommand(WorkflowRunId runId);

  /**
   * Asks for a run with its feed.
   *
   * @param runId the run
   * @return criteria
   */
  @Mapping(target = "runId", source = "runId")
  GetWorkflowRunCriteria toGetRunCriteria(WorkflowRunId runId);

  /**
   * Builds the command that answers a decision.
   *
   * @param runId the run
   * @param node the waiting node
   * @param outcome the chosen outcome
   * @param comment what the next nodes should know, may be empty
   * @return decide command
   */
  @Mapping(target = "runId", source = "runId")
  @Mapping(target = "node", source = "node")
  @Mapping(target = "outcome", source = "outcome")
  @Mapping(target = "comment", source = "comment")
  DecideWorkflowNodeCommand toDecideCommand(WorkflowRunId runId, String node, String outcome,
      String comment);
}
