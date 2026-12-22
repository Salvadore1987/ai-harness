package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.get} and {@code workflow.delete}.
 *
 * @param cwd project directory
 * @param name workflow name
 * @param scope {@code global} or {@code project}
 */
public record WorkflowReferenceParams(
    @Nullable String cwd, @Nullable String name, @Nullable String scope) {
}
