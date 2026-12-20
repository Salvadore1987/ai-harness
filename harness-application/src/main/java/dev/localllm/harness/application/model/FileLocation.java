package dev.localllm.harness.application.model;

/**
 * Where the file that a tool call changes really is.
 */
public enum FileLocation {
  /** Inside the working directory. */
  PROJECT,
  /** The permission settings of the project. */
  PERMISSION_SETTINGS,
  /** Outside the working directory, or the call does not name a readable path. */
  OUTSIDE
}
