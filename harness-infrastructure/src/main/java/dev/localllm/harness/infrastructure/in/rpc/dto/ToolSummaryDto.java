package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * A tool the agent may call.
 *
 * @param name tool name
 * @param description what the tool does
 * @param source {@code builtin} or {@code mcp}
 * @param server MCP server of the tool, {@code null} for built-in tools
 */
public record ToolSummaryDto(
    String name,
    String description,
    String source,
    @Nullable String server) {
}
