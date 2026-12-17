package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code provider.list}.
 *
 * @param providers providers with their availability
 */
public record ProviderListResult(List<ProviderSummaryDto> providers) {
}
