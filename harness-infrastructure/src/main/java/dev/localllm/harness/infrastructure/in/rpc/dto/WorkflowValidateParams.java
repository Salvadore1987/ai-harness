package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.validate}.
 *
 * @param definition the workflow, also a draft
 */
public record WorkflowValidateParams(
    @Nullable WorkflowDefinitionDto definition) {
}
