package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A broken rule of a workflow, or a warning.
 *
 * @param kind rule in lower case, such as {@code unknown_target}
 * @param node id of the node, {@code null} for the workflow
 * @param detail the wrong value
 * @param message description for the user
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowProblemDto(
    String kind, @Nullable String node, @Nullable String detail, String message) {
}
