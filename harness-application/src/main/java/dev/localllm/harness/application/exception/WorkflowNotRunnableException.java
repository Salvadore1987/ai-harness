package dev.localllm.harness.application.exception;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import dev.localllm.harness.application.model.WorkflowProblem;

/**
 * A workflow with mistakes, or one its environment is not ready for, cannot be started.
 */
public class WorkflowNotRunnableException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200021";

  private final transient List<WorkflowProblem> problems;

  /**
   * Creates the exception for a file that cannot be read.
   *
   * @param name workflow name
   * @param error why it cannot be read
   */
  public WorkflowNotRunnableException(String name, String error) {
    super(CODE, "Workflow " + name + " cannot be read: " + error);
    this.problems = List.of();
  }

  /**
   * Creates the exception for a workflow with problems.
   *
   * @param name workflow name
   * @param problems what has to be fixed
   */
  public WorkflowNotRunnableException(String name, List<WorkflowProblem> problems) {
    super(CODE, "Workflow " + name + " cannot run: " + problems.stream()
        .map(WorkflowNotRunnableException::text).collect(Collectors.joining("; ")));
    this.problems = List.copyOf(problems);
  }

  /**
   * Tells what has to be fixed.
   *
   * @return the problems, empty for a file that cannot be read
   */
  public List<WorkflowProblem> getProblems() {
    return problems;
  }

  private static String text(WorkflowProblem problem) {
    return Stream.of(problem.node(), problem.kind(), problem.detail()).filter(Objects::nonNull)
        .map(String::valueOf).collect(Collectors.joining(" "));
  }
}
