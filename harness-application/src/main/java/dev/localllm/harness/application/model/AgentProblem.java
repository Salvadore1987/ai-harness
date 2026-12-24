package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A mistake in an agent.
 *
 * @param kind the broken rule
 * @param detail the wrong value or the name of the field, if there is one
 */
public record AgentProblem(Kind kind, @Nullable String detail) {

  /**
   * Tells whether the agent cannot be used because of the problem.
   *
   * @return {@code false} for a warning
   */
  public boolean blocking() {
    return kind != Kind.IGNORED_FIELD;
  }

  /** Rules of an agent. */
  public enum Kind {
    /** The name cannot be a file name. */
    INVALID_NAME,
    /** The agent needs the field. */
    FIELD_REQUIRED,
    /** The harness does not know the value of the field. */
    INVALID_VALUE,
    /** The provider is not configured. */
    UNKNOWN_PROVIDER,
    /** The session sees no such skill. */
    UNKNOWN_SKILL,
    /** A warning: the harness does not apply the field. */
    IGNORED_FIELD
  }
}
