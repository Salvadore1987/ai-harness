package dev.localllm.harness.infrastructure.out.workflow.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * The {@code run.json} of a workflow run.
 *
 * @param id id of the run
 * @param definition the workflow as it was when the run started, or as a resume reloaded it
 * @param agents copies of the agents the nodes name, absent if they name none
 * @param scope where the file of the workflow lives, absent in runs started before it was kept
 * @param revision revision of the file the definition was read from, absent as the scope
 * @param cwd directory the agents work in
 * @param input task of the run
 * @param status state of the run
 * @param active nodes the run is at
 * @param nodes states of the entered nodes by id
 * @param result answer of the last node of a completed run
 * @param startedAt when the run was started
 * @param finishedAt when the run ended or was stopped
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunFile(
    String id,
    WorkflowFile definition,
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    @Nullable Map<String, WorkflowRunFileAgent> agents,
    @Nullable WorkflowScope scope,
    @Nullable String revision,
    String cwd,
    String input,
    WorkflowRunStatus status,
    List<String> active,
    Map<String, WorkflowRunFileNode> nodes,
    @Nullable String result,
    Instant startedAt,
    @Nullable Instant finishedAt) {
}
