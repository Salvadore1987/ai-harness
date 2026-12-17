import { describe, expect, it } from 'vitest';
import { applyMcpStatus, type McpServerStatus } from './mcp';

describe('applyMcpStatus', () => {
  it('appends a new server and replaces a known one in place', () => {
    // Arrange
    const servers: McpServerStatus[] = [
      { server: 'github', state: 'connecting' },
      { server: 'postgres', state: 'connecting' },
    ];

    // Act
    const added = applyMcpStatus(servers, { server: 'files', state: 'connecting' });
    const updated = applyMcpStatus(added, { server: 'github', state: 'connected', tools: 12 });

    // Assert
    expect(updated).toEqual([
      { server: 'github', state: 'connected', tools: 12 },
      { server: 'postgres', state: 'connecting' },
      { server: 'files', state: 'connecting' },
    ]);
    expect(servers).toHaveLength(2);
  });
});
