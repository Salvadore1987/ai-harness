package dev.localllm.harness.application.dto.command;

/**
 * Removes a memory entry.
 *
 * @param reference full id of the entry or its short form
 */
public record DeleteMemoryCommand(String reference) {
}
