package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.export}.
 *
 * @param cwd project directory
 * @param name agent name
 * @param scope {@code global} or {@code project}; absent for the agent the directory uses
 * @param path file to write, an existing one is replaced; absent for no file, a relative path is
 *     resolved against {@code cwd}
 * @param modelInherit whether to write {@code model: inherit} for Claude Code; {@code false} when
 *     absent
 */
public record AgentExportParams(
    @Nullable String cwd,
    @Nullable String name,
    @Nullable String scope,
    @Nullable String path,
    @Nullable Boolean modelInherit) {
}
