package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.export}.
 *
 * @param sessionId stored session to export; the current session when absent
 * @param path file to write, relative to the directory of the session or absolute; empty for a
 *     generated name; no file is written when absent
 * @param includeThinking whether to include the stored reasoning; {@code false} when absent
 * @param includeTools whether to include the tool calls; {@code true} when absent
 */
public record SessionExportParams(
    @Nullable String sessionId,
    @Nullable String path,
    @Nullable Boolean includeThinking,
    @Nullable Boolean includeTools) {
}
