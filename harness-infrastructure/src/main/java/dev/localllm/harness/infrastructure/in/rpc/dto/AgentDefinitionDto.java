package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * An agent in the shape of its file.
 *
 * @param name agent name
 * @param description when to use the agent
 * @param provider provider id
 * @param model model of the provider
 * @param thinking whether the model thinks
 * @param skills names of the skills whose text goes into the prompt
 * @param systemPrompt the role
 * @param permissionMode {@code plan}, {@code default}, {@code acceptEdits} or {@code auto}; absent
 *     for the mode of the caller
 * @param memory {@code user} or {@code project}; absent for no memory of its own
 * @param extra fields of the file the harness does not apply
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentDefinitionDto(
    @Nullable String name,
    @Nullable String description,
    @Nullable String provider,
    @Nullable String model,
    @Nullable Boolean thinking,
    @Nullable List<String> skills,
    @Nullable String systemPrompt,
    @Nullable String permissionMode,
    @Nullable String memory,
    @Nullable Map<String, @Nullable Object> extra) {
}
