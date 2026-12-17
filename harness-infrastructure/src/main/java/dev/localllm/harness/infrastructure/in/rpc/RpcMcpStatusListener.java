package dev.localllm.harness.infrastructure.in.rpc;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;
import dev.localllm.harness.infrastructure.out.mcp.McpServerStatus;
import dev.localllm.harness.infrastructure.out.mcp.McpStatusListener;

/**
 * Reports the MCP startup to the desktop client: server states as {@code mcp.status},
 * configuration problems as {@code log} warnings.
 */
@Component
public class RpcMcpStatusListener implements McpStatusListener {

  private final RpcNotifier notifier;
  private final RpcNotificationMapper mapper;

  /**
   * Creates the listener.
   *
   * @param notifier sends the notifications
   * @param mapper builds their params
   */
  public RpcMcpStatusListener(RpcNotifier notifier, RpcNotificationMapper mapper) {
    this.notifier = notifier;
    this.mapper = mapper;
  }

  @Override
  public void onStatus(McpServerStatus status) {
    notifier.notify("mcp.status", mapper.toMcpStatus(status));
  }

  @Override
  public void onProblem(String message) {
    notifier.log(RpcNotifier.WARN, message);
  }
}
