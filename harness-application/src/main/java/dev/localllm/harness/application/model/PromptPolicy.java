package dev.localllm.harness.application.model;

/**
 * Limits of the system prompt sections.
 *
 * @param instructionsMaxChars characters of all {@code INIT.md} files together; the rest is cut
 * @param memoryMaxChars characters of the memory entries; older entries that do not fit are
 *     left out
 */
public record PromptPolicy(int instructionsMaxChars, int memoryMaxChars) {
}
