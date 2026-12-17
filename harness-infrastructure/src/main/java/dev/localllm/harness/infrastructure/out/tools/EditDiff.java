package dev.localllm.harness.infrastructure.out.tools;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ToolResult;

/**
 * Recognizes the unified diff that a successful {@code edit_file} returns, so that the console
 * and the desktop client can show it as a diff rather than as plain output.
 */
public final class EditDiff {

  /** Name of the tool whose successful output is a diff. */
  public static final String TOOL_NAME = "edit_file";

  private EditDiff() {
  }

  /**
   * Whether the output is the diff of a successful {@code edit_file}.
   *
   * @param result outcome of the call
   * @return {@code true} for a diff
   */
  public static boolean isDiff(ToolResult result) {
    return !result.error() && TOOL_NAME.equals(result.toolName());
  }

  /**
   * First line of the output of {@code edit_file}: {@code Edited <path>}.
   *
   * @param result outcome of a successful {@code edit_file}
   * @return the headline
   */
  public static String headline(ToolResult result) {
    String output = result.output();
    int newline = output.indexOf('\n');
    return newline < 0 ? output : output.substring(0, newline);
  }

  /**
   * The unified diff after the headline, or {@code null} if the output is not a diff.
   *
   * @param result outcome of a call
   * @return the diff, {@code null} for other tools and for failures
   */
  public static @Nullable String diff(ToolResult result) {
    if (!isDiff(result)) {
      return null;
    }
    String output = result.output();
    int newline = output.indexOf('\n');
    return newline < 0 ? "" : output.substring(newline + 1);
  }
}
