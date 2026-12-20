package dev.localllm.harness.application.exception;

/**
 * Thrown when a project knowledge collection is created outside a project.
 */
public class KnowledgeRequiresProjectException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200011";

  /**
   * Creates the exception.
   *
   * @param workingDirectory directory of the session
   */
  public KnowledgeRequiresProjectException(String workingDirectory) {
    super(CODE, workingDirectory + " is not a project, create a global collection");
  }
}
