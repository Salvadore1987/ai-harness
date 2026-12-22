package dev.localllm.harness.infrastructure.in.cli;

import java.util.UUID;

import picocli.CommandLine;

import dev.localllm.harness.application.model.WorkflowRunId;

/**
 * Converts the id of a workflow run, as {@code harness workflow runs} prints it.
 */
public class WorkflowRunIdConverter implements CommandLine.ITypeConverter<WorkflowRunId> {

  @Override
  public WorkflowRunId convert(String value) {
    try {
      return new WorkflowRunId(UUID.fromString(value));
    } catch (IllegalArgumentException e) {
      throw new CommandLine.TypeConversionException(
          "expected a run id from 'harness workflow runs', got '" + value + "'");
    }
  }
}
