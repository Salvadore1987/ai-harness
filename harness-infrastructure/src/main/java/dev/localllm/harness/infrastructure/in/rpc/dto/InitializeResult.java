package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code initialize}.
 *
 * @param protocolVersion protocol version of the harness
 * @param harnessVersion version of the harness
 * @param providers providers with their availability
 * @param state current conversation state
 */
public record InitializeResult(
    String protocolVersion,
    String harnessVersion,
    List<ProviderSummaryDto> providers,
    SessionStateDto state) {
}
