package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code knowledge.export}.
 *
 * @param collection id of the collection, or its name as the directory sees it
 * @param path file or directory to write to; absent for a file named after the collection in the
 *     directory of the session
 * @param format {@code bundle} (default, can be imported back) or {@code jsonl}
 * @param vectors whether to export the vectors too, on by default
 * @param cwd directory of a session, absolute; absent for the current one
 */
public record KnowledgeExportParams(
    @Nullable String collection,
    @Nullable String path,
    @Nullable String format,
    @Nullable Boolean vectors,
    @Nullable String cwd) {
}
