package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.save}.
 *
 * @param cwd project directory
 * @param scope {@code global} or {@code project}
 * @param definition the agent
 * @param revision revision of the file the editor opened, {@code null} for a new one
 */
public record AgentSaveParams(
    @Nullable String cwd,
    @Nullable String scope,
    @Nullable AgentDefinitionDto definition,
    @Nullable String revision) {
}
