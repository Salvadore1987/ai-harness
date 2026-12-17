package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code session.history}.
 *
 * @param messages messages, oldest first, without system messages
 */
public record SessionHistoryResult(List<HistoryMessageDto> messages) {
}
