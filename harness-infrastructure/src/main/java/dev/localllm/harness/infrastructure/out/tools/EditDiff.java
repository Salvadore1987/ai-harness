package dev.localllm.harness.infrastructure.out.tools;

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
}
