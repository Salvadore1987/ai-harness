package dev.localllm.harness.infrastructure.out.workflow.dto;

import java.time.Duration;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.TokenUsage;

/**
 * State of a node in {@code run.json}.
 *
 * @param status state of the last visit
 * @param visits number of visits
 * @param visitsBeforeResume visits the limit does not count
 * @param question filled prompt of a decision
 * @param answer answer of the agent or comment of the user
 * @param outcome the chosen outcome
 * @param usage tokens of an agent
 * @param elapsed working time of an agent
 * @param failure why the last visit failed
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunFileNode(
    NodeStatus status,
    int visits,
    int visitsBeforeResume,
    @Nullable String question,
    @Nullable String answer,
    @Nullable String outcome,
    @Nullable TokenUsage usage,
    @Nullable Duration elapsed,
    @Nullable NodeFailure failure) {
}
