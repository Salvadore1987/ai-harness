package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params and result of {@code agent.autostart.toggle}.
 *
 * @param enabled whether agents the model chose start without a question
 */
public record AgentAutostartDto(
    @Nullable Boolean enabled) {
}
