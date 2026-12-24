package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A broken rule of an agent, or a warning.
 *
 * @param kind rule in lower case, such as {@code unknown_skill}
 * @param detail the wrong value or the name of the field
 * @param message description for the user
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AgentProblemDto(
    String kind,
    @Nullable String detail,
    String message) {
}
