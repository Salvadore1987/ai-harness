package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.ToolSpec;

/**
 * Starts servers that offer the harness tools to an agent engine running in another process,
 * such as the MCP server Claude Code connects to.
 */
public interface ToolServerPort {

  /**
   * Starts a server on the loopback interface with a new port and a new access token.
   *
   * @param tools tools the server lists; calls of other tools are rejected
   * @return the running server, closed by the caller together with the engine process
   */
  ToolServer start(List<ToolSpec> tools);
}
