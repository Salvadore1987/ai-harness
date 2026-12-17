import type { NotificationMap } from './protocol';

/** Last known state of one MCP server (`mcp.status`). */
export type McpServerStatus = NotificationMap['mcp.status'];

/** Replaces the state of the server in place, or appends a server seen for the first time. */
export function applyMcpStatus(
  servers: readonly McpServerStatus[],
  status: McpServerStatus,
): McpServerStatus[] {
  const index = servers.findIndex((item) => item.server === status.server);
  if (index === -1) {
    return [...servers, status];
  }
  return servers.map((item, i) => (i === index ? status : item));
}
