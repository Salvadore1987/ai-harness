package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A workflow, in the shape of its file.
 *
 * @param name workflow name
 * @param description what it is for
 * @param start id of the first node
 * @param nodes nodes by id, in order
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowDefinitionDto(
    String name,
    @Nullable String description,
    @Nullable String start,
    Map<String, WorkflowNodeDto> nodes) {
}
