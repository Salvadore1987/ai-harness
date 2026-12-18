package dev.localllm.harness.application.model;

/**
 * Limits of the system prompt sections.
 *
 * @param instructionsMaxChars characters of all {@code INIT.md} files together; the rest is cut
 */
public record PromptPolicy(int instructionsMaxChars) {
}
