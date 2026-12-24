package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params and result of {@code agent.parallel.set}.
 *
 * @param maxParallel how many agents of one turn may work at a time
 */
public record AgentParallelDto(
    @Nullable Integer maxParallel) {
}
