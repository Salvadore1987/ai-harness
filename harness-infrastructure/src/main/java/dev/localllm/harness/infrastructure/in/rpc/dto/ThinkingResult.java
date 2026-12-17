package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code thinking.toggle}.
 *
 * @param enabled whether thinking is now requested
 */
public record ThinkingResult(boolean enabled) {
}
