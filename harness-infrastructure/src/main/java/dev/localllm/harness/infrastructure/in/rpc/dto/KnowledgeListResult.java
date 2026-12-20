package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code knowledge.list}.
 *
 * @param collections global first, then by project
 */
public record KnowledgeListResult(
    List<KnowledgeCollectionDto> collections) {
}
