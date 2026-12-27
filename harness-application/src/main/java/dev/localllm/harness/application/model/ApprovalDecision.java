package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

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
    /**
     * Run this change of a file and make the following ones without a question, see
     * {@link ApprovalRequest#editsOffered()}.
     */
    ALLOW_EDITS,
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
   * Builds the consent to this change of a file and the following ones in the project.
   *
   * @return decision without a comment
   */
  public static ApprovalDecision allowEdits() {
    return new ApprovalDecision(Answer.ALLOW_EDITS, "");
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

  /**
   * Reads the decision as the answer to a presented plan.
   *
   * @return mode the plan is carried out in: {@code MANUAL} for a single consent,
   *     {@code ACCEPT_EDITS} for a lasting one; {@code null} if the plan needs more work
   */
  public @Nullable PermissionMode planMode() {
    return switch (answer) {
      case ALLOW -> PermissionMode.MANUAL;
      case ALWAYS_ALLOW, ALLOW_EDITS -> PermissionMode.ACCEPT_EDITS;
      case REJECT -> null;
    };
  }
}
