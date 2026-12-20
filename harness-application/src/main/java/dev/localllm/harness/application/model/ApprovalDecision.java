package dev.localllm.harness.application.model;

/**
 * Answer of the user to an {@link ApprovalRequest}.
 *
 * @param answer what the user chose
 * @param comment what the model should know about a rejection; may be empty
 */
public record ApprovalDecision(Answer answer, String comment) {

  /** Choice of the user. */
  public enum Answer {
    /** Run this call. */
    ALLOW,
    /** Run this call and stop asking about the same ones in the project. */
    ALWAYS_ALLOW,
    /** Do not run the call. */
    REJECT
  }

  /**
   * Builds the consent to one call.
   *
   * @return decision without a comment
   */
  public static ApprovalDecision allow() {
    return new ApprovalDecision(Answer.ALLOW, "");
  }

  /**
   * Builds the consent to this call and the same ones later.
   *
   * @return decision without a comment
   */
  public static ApprovalDecision alwaysAllow() {
    return new ApprovalDecision(Answer.ALWAYS_ALLOW, "");
  }

  /**
   * Builds a refusal.
   *
   * @param comment reason for the model, may be empty
   * @return decision with the comment
   */
  public static ApprovalDecision reject(String comment) {
    return new ApprovalDecision(Answer.REJECT, comment);
  }
}
