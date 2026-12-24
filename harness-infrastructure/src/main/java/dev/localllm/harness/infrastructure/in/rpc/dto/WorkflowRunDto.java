package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Snapshot of a run.
 *
 * @param runId id of the run
 * @param workflowName name of the workflow
 * @param definition the workflow the run goes by
 * @param scope where the file of the workflow lives in lower case, absent for an old run
 * @param revision revision of the file the definition was read from, absent for an old run
 * @param agents revisions of the copies of the agents its nodes name, by agent name
 * @param cwd directory the agents work in
 * @param input task of the run
 * @param status state in lower case
 * @param active nodes that work, wait or are next
 * @param nodes states of the entered nodes
 * @param result answer of the last node of a completed run
 * @param startedAt start, ISO-8601
 * @param finishedAt end or stop, ISO-8601
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunDto(
    String runId,
    String workflowName,
    WorkflowDefinitionDto definition,
    @Nullable String scope,
    @Nullable String revision,
    Map<String, String> agents,
    String cwd,
    String input,
    String status,
    List<String> active,
    Map<String, WorkflowNodeStateDto> nodes,
    @Nullable String result,
    String startedAt,
    @Nullable String finishedAt) {
}
