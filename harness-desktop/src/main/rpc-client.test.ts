import { describe, expect, it } from 'vitest';
import { HarnessRpcError, RpcErrorCode, type Notification } from '../shared/protocol';
import { RpcClient } from './rpc-client';

function createClient() {
  const written: string[] = [];
  const notifications: Notification[] = [];
  const protocolErrors: string[] = [];
  const client = new RpcClient((line) => written.push(line), {
    onNotification: (notification) => notifications.push(notification),
    onProtocolError: (message) => protocolErrors.push(message),
  });
  const sent = () => written.map((line) => JSON.parse(line) as Record<string, unknown>);
  return { client, written, sent, notifications, protocolErrors };
}

describe('RpcClient', () => {
  it('writes numbered requests, one per line, without params when there are none', () => {
    // Arrange
    const { client, written, sent } = createClient();

    // Act
    void client.request('session.list', { cwd: '/tmp' });
    void client.request('context.usage', undefined);

    // Assert
    expect(written.every((line) => line.endsWith('\n') && !line.slice(0, -1).includes('\n'))).toBe(
      true,
    );
    expect(sent()).toEqual([
      { jsonrpc: '2.0', id: 1, method: 'session.list', params: { cwd: '/tmp' } },
      { jsonrpc: '2.0', id: 2, method: 'context.usage' },
    ]);
  });

  it('resolves each request with the response of the same id, in any order', async () => {
    // Arrange
    const { client } = createClient();
    const first = client.request('turn.send', { text: 'a' });
    const second = client.request('turn.send', { text: 'b' });

    // Act
    client.handleLine('{"jsonrpc":"2.0","id":2,"result":{"turnId":"t2"}}');
    client.handleLine('{"jsonrpc":"2.0","id":1,"result":{"turnId":"t1"}}');

    // Assert
    await expect(first).resolves.toEqual({ turnId: 't1' });
    await expect(second).resolves.toEqual({ turnId: 't2' });
    expect(client.pendingCount).toBe(0);
  });

  it('rejects with HarnessRpcError carrying the code and the harness code', async () => {
    // Arrange
    const { client } = createClient();
    const request = client.request('session.history', { sessionId: 'x' });

    // Act
    client.handleLine(
      '{"jsonrpc":"2.0","id":1,"error":{"code":300003,"message":"Сессия не найдена","data":{"harnessCode":"300003"}}}',
    );

    // Assert
    const error: unknown = await request.catch((e: unknown) => e);
    expect(error).toBeInstanceOf(HarnessRpcError);
    expect(error).toMatchObject({
      code: 300003,
      message: 'Сессия не найдена',
      harnessCode: '300003',
    });
  });

  it('dispatches messages without id as notifications', () => {
    // Arrange
    const { client, notifications } = createClient();

    // Act
    client.handleLine(
      '{"jsonrpc":"2.0","method":"turn.content","params":{"turnId":"t","text":"Hi"}}',
    );

    // Assert
    expect(notifications).toEqual([
      { method: 'turn.content', params: { turnId: 't', text: 'Hi' } },
    ]);
  });

  it('reports malformed lines and unknown ids without failing pending requests', () => {
    // Arrange
    const { client, protocolErrors } = createClient();
    void client.request('provider.list', undefined);

    // Act
    client.handleLine('not json');
    client.handleLine('{"id":1,"result":{}}');
    client.handleLine('{"jsonrpc":"2.0","id":42,"result":{}}');

    // Assert
    expect(protocolErrors).toEqual([
      'Строка не разбирается как JSON',
      'Сообщение не по JSON-RPC 2.0',
      'Ответ на неизвестный запрос 42',
    ]);
    expect(client.pendingCount).toBe(1);
  });

  it('rejects every pending request when the process exits', async () => {
    // Arrange
    const { client } = createClient();
    const first = client.request('provider.list', undefined);
    const second = client.request('tools.list', {});

    // Act
    client.rejectAll('Harness завершился (код 1)');

    // Assert
    await expect(first).rejects.toMatchObject({
      code: RpcErrorCode.PROCESS_EXITED,
      message: 'Harness завершился (код 1)',
    });
    await expect(second).rejects.toBeInstanceOf(HarnessRpcError);
    expect(client.pendingCount).toBe(0);
  });

  it('rejects at once and forgets the request when writing fails', async () => {
    // Arrange
    const client = new RpcClient(
      () => {
        throw new Error('EPIPE');
      },
      { onNotification: () => undefined, onProtocolError: () => undefined },
    );

    // Act
    const request = client.request('provider.list', undefined);

    // Assert
    await expect(request).rejects.toThrow('EPIPE');
    expect(client.pendingCount).toBe(0);
  });
});
