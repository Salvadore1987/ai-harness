package dev.localllm.harness.infrastructure.in.cli;

import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.TypeConversionException;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Reads where an agent lives: {@code project} or {@code global}.
 */
public final class WorkflowScopeConverter implements ITypeConverter<WorkflowScope> {

  @Override
  public WorkflowScope convert(String value) {
    return switch (value) {
      case "project" -> WorkflowScope.PROJECT;
      case "global" -> WorkflowScope.GLOBAL;
      default -> throw new TypeConversionException(
          "expected project or global but was '" + value + "'");
    };
  }
}
