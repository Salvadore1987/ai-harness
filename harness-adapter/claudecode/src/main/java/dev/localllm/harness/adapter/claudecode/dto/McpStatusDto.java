package dev.localllm.harness.adapter.claudecode.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Answer to the control request {@code mcp_status}.
 *
 * @param mcpServers servers of the process
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record McpStatusDto(List<McpServerStatusDto> mcpServers) {
}
