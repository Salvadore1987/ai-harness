package dev.localllm.harness.infrastructure.out.mcp;

/**
 * Receives the MCP startup events instead of the terminal, for example the desktop client.
 */
public interface McpStatusListener {

  /**
   * A server changed its state.
   *
   * @param status the new state
   */
  void onStatus(McpServerStatus status);

  /**
   * A configuration problem that does not stop the other servers.
   *
   * @param message what is wrong, in the user's language
   */
  void onProblem(String message);
}
