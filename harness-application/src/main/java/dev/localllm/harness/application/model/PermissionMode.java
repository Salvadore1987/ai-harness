package dev.localllm.harness.application.model;

/**
 * What the agent may do in a turn without asking the user.
 */
public enum PermissionMode {
  /** Reads the project only; changes and commands are refused. */
  PLAN,
  /** Asks before every change, command and request to the network. */
  MANUAL,
  /** Changes files of the project without a question, asks before the rest. */
  ACCEPT_EDITS,
  /** Asks only before dangerous commands and changes outside the project. */
  AUTO
}
