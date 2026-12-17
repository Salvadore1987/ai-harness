package dev.localllm.harness.infrastructure.out.mcp;

import org.jspecify.annotations.Nullable;

/**
 * Latest known state of an MCP server.
 *
 * @param server server name
 * @param state connection state
 * @param tools number of its tools once connected, {@code null} before
 * @param error short reason of a failure, {@code null} otherwise
 */
public record McpServerStatus(
    String server, McpServerState state, @Nullable Integer tools, @Nullable String error) {
}
