package dev.localllm.harness.infrastructure.out.mcp;

/**
 * Connection state of an MCP server.
 */
public enum McpServerState {
  /** The client is initializing the connection. */
  CONNECTING,
  /** The server answered and its tools are available. */
  CONNECTED,
  /** The server could not be reached; its tools are unavailable. */
  FAILED
}
