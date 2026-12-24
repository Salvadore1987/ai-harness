package dev.localllm.harness.application.dto.command;

import org.jspecify.annotations.Nullable;

/**
 * Request of the model to remove a memory entry. It reaches only the memory the model works with.
 *
 * @param reference full id of the entry or its short form
 * @param agent agent whose memory it is; {@code null} for the memory of the chat
 */
public record ForgetModelMemoryCommand(String reference, @Nullable String agent) {
}
