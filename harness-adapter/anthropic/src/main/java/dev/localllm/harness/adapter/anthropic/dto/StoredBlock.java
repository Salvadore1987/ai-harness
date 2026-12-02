package dev.localllm.harness.adapter.anthropic.dto;

import org.jspecify.annotations.Nullable;

/**
 * One content block of a Claude answer, stored to be sent back exactly as the API returned it.
 *
 * @param type block type: {@code thinking}, {@code redacted_thinking}, {@code text} or
 *     {@code tool_use}
 * @param text reasoning of a {@code thinking} block (possibly empty) or text of a {@code text}
 *     block
 * @param signature signature of a {@code thinking} block
 * @param data encrypted reasoning of a {@code redacted_thinking} block
 * @param id call id of a {@code tool_use} block
 * @param name tool of a {@code tool_use} block
 * @param input JSON input of a {@code tool_use} block
 */
public record StoredBlock(
    String type,
    @Nullable String text,
    @Nullable String signature,
    @Nullable String data,
    @Nullable String id,
    @Nullable String name,
    @Nullable String input) {

  /** Type of a block with readable (possibly empty) reasoning and its signature. */
  public static final String THINKING = "thinking";
  /** Type of a block with encrypted reasoning. */
  public static final String REDACTED_THINKING = "redacted_thinking";
  /** Type of a text block. */
  public static final String TEXT = "text";
  /** Type of a tool call block. */
  public static final String TOOL_USE = "tool_use";
}
