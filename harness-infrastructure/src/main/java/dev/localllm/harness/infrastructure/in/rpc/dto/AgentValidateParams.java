package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code agent.validate}.
 *
 * @param cwd project directory, tells the visible skills
 * @param definition the agent, also a draft
 */
public record AgentValidateParams(
    @Nullable String cwd,
    @Nullable AgentDefinitionDto definition) {
}
