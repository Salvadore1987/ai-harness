package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.save}.
 *
 * @param cwd project directory
 * @param scope {@code global} or {@code project}
 * @param definition the workflow
 * @param revision revision of the file the editor opened, {@code null} for a new one
 */
public record WorkflowSaveParams(
    @Nullable String cwd,
    @Nullable String scope,
    @Nullable WorkflowDefinitionDto definition,
    @Nullable String revision) {
}
