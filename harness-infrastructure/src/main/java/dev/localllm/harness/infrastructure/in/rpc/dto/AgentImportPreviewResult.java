package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code agent.import.preview}: nothing is stored yet.
 *
 * @param definition the agent; an empty provider or model is to be asked for
 * @param problems problems of the agent
 * @param taken agents that already have the name
 */
public record AgentImportPreviewResult(
    AgentDefinitionDto definition,
    List<AgentProblemDto> problems,
    List<AgentTakenDto> taken) {
}
