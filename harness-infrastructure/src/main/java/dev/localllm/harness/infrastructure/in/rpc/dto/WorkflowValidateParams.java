package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.validate}.
 *
 * @param definition the workflow, also a draft
 * @param cwd project directory, tells the visible agents; absent for the global ones
 */
public record WorkflowValidateParams(
    @Nullable WorkflowDefinitionDto definition,
    @Nullable String cwd) {
}
