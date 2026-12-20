package dev.localllm.harness.infrastructure.out.workflow.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A workflow file. Fields are nullable because the file is edited by hand.
 *
 * @param name name of the workflow, the same as of the file
 * @param description what it is for
 * @param start id of the first node
 * @param nodes nodes by id
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record WorkflowFile(
    @Nullable String name,
    @Nullable String description,
    @Nullable String start,
    @Nullable Map<String, WorkflowFileNode> nodes) {
}
