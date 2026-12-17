package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code session.compact}.
 *
 * @param compacted whether the history was shortened
 * @param summarized whether the model wrote a summary of the dropped part
 * @param tokensBefore estimated tokens before
 * @param tokensAfter estimated tokens after
 */
public record CompactionDto(
    boolean compacted,
    boolean summarized,
    int tokensBefore,
    int tokensAfter) {
}
