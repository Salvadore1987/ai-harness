package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code session.list}.
 *
 * @param sessions stored sessions of the directory, newest first
 */
public record SessionListResult(List<SessionSummaryDto> sessions) {
}
