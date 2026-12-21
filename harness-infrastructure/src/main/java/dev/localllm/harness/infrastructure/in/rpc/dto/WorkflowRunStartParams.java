package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.start}.
 *
 * @param cwd directory the agents work in
 * @param name workflow name
 * @param input task of the run
 */
public record WorkflowRunStartParams(
    @Nullable String cwd, @Nullable String name, @Nullable String input) {
}
