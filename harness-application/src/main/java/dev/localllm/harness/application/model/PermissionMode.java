package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * What the agent may do in a turn without asking the user; from the strictest to the freest.
 */
public enum PermissionMode {
  /** Reads the project only; changes and commands are refused. */
  PLAN,
  /** Asks before every change, command and request to the network. */
  MANUAL,
  /** Changes files of the project without a question, asks before the rest. */
  ACCEPT_EDITS,
  /** Asks only before dangerous commands and changes outside the project. */
  AUTO;

  /**
   * Picks the stricter of two modes.
   *
   * @param other the other mode, {@code null} if there is none
   * @return the mode that allows less
   */
  public PermissionMode stricter(@Nullable PermissionMode other) {
    return other != null && other.compareTo(this) < 0 ? other : this;
  }
}
