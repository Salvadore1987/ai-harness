package dev.localllm.harness.application.dto.command;

/**
 * Changes the text of a memory entry.
 *
 * @param reference full id of the entry or its short form
 * @param text new text
 */
public record UpdateMemoryCommand(String reference, String text) {
}
