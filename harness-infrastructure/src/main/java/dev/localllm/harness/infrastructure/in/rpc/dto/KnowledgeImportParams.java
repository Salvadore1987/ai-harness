package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.import}.
 *
 * @param path bundle file
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeImportParams(
    @Nullable String path,
    @Nullable String cwd) {
}
