package dev.localllm.harness.application.exception;

/**
 * An agent node of a workflow could not give a result the next nodes can use.
 */
public class WorkflowNodeFailedException extends HarnessException {

  private static final long serialVersionUID = 1L;

  /** Error code of this failure. */
  public static final String CODE = "200018";

  private final Reason reason;

  /**
   * Creates the exception.
   *
   * @param reason what went wrong
   * @param message user-facing message
   */
  public WorkflowNodeFailedException(Reason reason, String message) {
    super(CODE, message);
    this.reason = reason;
  }

  /**
   * Tells what went wrong.
   *
   * @return the reason
   */
  public Reason getReason() {
    return reason;
  }

  /**
   * Why a node failed.
   */
  public enum Reason {
    /** The agent chose no outcome, even after a reminder. */
    OUTCOME_MISSING,
    /** The agent ended its turn with an empty answer, even after a reminder. */
    EMPTY_ANSWER,
    /** The prompt with the answers of other nodes does not fit the context window. */
    PROMPT_TOO_LONG,
    /** The answer broke off; a part of it is not passed on. */
    ANSWER_CUT_SHORT,
    /** A tool of the node is not registered. */
    UNKNOWN_TOOL,
    /** The node has used all its visits. */
    VISIT_LIMIT,
    /** Anything else, such as an error of the provider or the step limit of the agent. */
    ERROR
  }
}
