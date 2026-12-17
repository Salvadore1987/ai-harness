package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code session.purge}.
 *
 * @param deletedCount number of deleted sessions
 */
public record PurgeResult(int deletedCount) {
}
