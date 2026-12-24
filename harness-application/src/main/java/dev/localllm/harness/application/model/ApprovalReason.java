package dev.localllm.harness.application.model;

/**
 * Why a tool call needs the consent of the user.
 */
public enum ApprovalReason {
  /** The permission mode asks before calls of this kind. */
  MODE,
  /** The call changes a file outside the project. */
  OUTSIDE_PROJECT,
  /** The call changes the permission settings of the project. */
  PERMISSION_SETTINGS,
  /** The command is on the list of dangerous commands. */
  DANGEROUS_COMMAND,
  /** The model chose an agent the user has not named, and the session does not start it itself. */
  AGENT_RUN,
  /** The model wants to create an agent, see {@link ApprovalRequest#agentFile()}. */
  AGENT_CREATE,
  /** The call presents a plan, see {@link ApprovalDecision#planMode()}. */
  PLAN
}
