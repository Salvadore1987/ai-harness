package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Estimated tokens of one part of the request in {@code context.usage}.
 *
 * @param kind {@code base}, {@code instructions} or {@code history}
 * @param tokens estimated tokens
 */
public record ContextSectionDto(String kind, int tokens) {
}
