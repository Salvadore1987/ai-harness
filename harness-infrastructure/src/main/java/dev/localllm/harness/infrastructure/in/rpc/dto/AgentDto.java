package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Result of {@code agent.get}.
 *
 * @param name agent name
 * @param scope {@code global} or {@code project}
 * @param definition the agent, absent if its file cannot be read
 * @param error why the file cannot be read
 * @param revision revision to save with
 * @param workflows names of the workflows that name the agent
 * @param problems problems of the agent
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentDto(
    String name,
    String scope,
    @Nullable AgentDefinitionDto definition,
    @Nullable String error,
    String revision,
    List<String> workflows,
    List<AgentProblemDto> problems) {
}
