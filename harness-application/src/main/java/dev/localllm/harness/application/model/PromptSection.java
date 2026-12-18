package dev.localllm.harness.application.model;

/**
 * One section of the system prompt.
 *
 * @param kind what the section holds
 * @param text section text as it is sent
 */
public record PromptSection(PromptSectionKind kind, String text) {
}
