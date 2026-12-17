package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * Params of {@code mcp.status}.
 *
 * @param server server name
 * @param state {@code connecting}, {@code connected} or {@code failed}
 * @param tools number of tools once connected, absent before
 * @param error reason of a failure, absent otherwise
 */
public record McpStatusParams(
    String server,
    String state,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Integer tools,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String error) {
}
