package dev.localllm.harness.application.model;

import java.util.regex.Pattern;

import dev.localllm.harness.application.exception.InvalidWorkflowNameException;

/**
 * Name of a workflow that is safe to use as a file name.
 *
 * @param value lower-case letters, digits and hyphens, at most 64 characters
 */
public record WorkflowName(String value) {

  private static final Pattern SLUG = Pattern.compile("[a-z0-9-]{1,64}");

  /**
   * Checks the name.
   *
   * @param value the name
   * @throws InvalidWorkflowNameException if it has other characters or a wrong length
   */
  public WorkflowName {
    if (!isValid(value)) {
      throw new InvalidWorkflowNameException(value);
    }
  }

  /**
   * Tells whether a text can be a name.
   *
   * @param text the text
   * @return whether it can
   */
  public static boolean isValid(String text) {
    return SLUG.matcher(text).matches();
  }

  @Override
  public String toString() {
    return value;
  }
}
