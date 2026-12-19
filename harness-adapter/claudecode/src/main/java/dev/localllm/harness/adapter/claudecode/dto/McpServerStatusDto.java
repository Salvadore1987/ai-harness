package dev.localllm.harness.adapter.claudecode.dto;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * State of one MCP server in the answer to {@code mcp_status}. The answer also carries the
 * configuration of the server with its headers, so it is never logged as it is.
 *
 * @param name server name
 * @param status {@code connected}, {@code failed}, {@code pending}, …
 * @param error why the server failed, {@code null} otherwise
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record McpServerStatusDto(String name, String status, @Nullable String error) {
}
