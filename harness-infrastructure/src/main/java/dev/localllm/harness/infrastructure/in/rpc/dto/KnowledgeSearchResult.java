package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code knowledge.search}.
 *
 * @param hits closest first
 */
public record KnowledgeSearchResult(
    List<KnowledgeHitDto> hits) {
}
