package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code tools.list}.
 *
 * @param tools available tools
 */
public record ToolListResult(List<ToolSummaryDto> tools) {
}
