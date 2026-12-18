package dev.localllm.harness.application.dto.result;

import dev.localllm.harness.application.model.PromptSectionKind;

/**
 * Estimated tokens of one part of the request.
 *
 * @param kind part of the request
 * @param tokens estimated tokens
 */
public record ContextSectionResult(PromptSectionKind kind, int tokens) {
}
