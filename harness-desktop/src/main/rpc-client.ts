import {
  HarnessRpcError,
  RpcErrorCode,
  type Notification,
  type RequestMethod,
  type RequestParams,
  type RequestResult,
  type RpcErrorObject,
} from '../shared/protocol';
import { encodeLine } from './ndjson';

interface Pending {
  method: string;
  resolve: (result: unknown) => void;
  reject: (error: Error) => void;
}

export interface RpcClientEvents {
  /** A notification from the harness (a message without `id`). */
  onNotification: (notification: Notification) => void;
  /** A line that is not a JSON-RPC message this client expects. */
  onProtocolError: (message: string, line: string) => void;
}

/**
 * JSON-RPC 2.0 client over a line transport: numbers requests, matches responses by `id`,
 * dispatches notifications. Knows nothing about processes.
 */
export class RpcClient {
  private readonly pending = new Map<number, Pending>();
  private nextId = 1;

  constructor(
    private readonly write: (line: string) => void,
    private readonly events: RpcClientEvents,
  ) {}

  request<M extends RequestMethod>(method: M, params: RequestParams<M>): Promise<RequestResult<M>> {
    const id = this.nextId++;
    const message =
      params === undefined
        ? { jsonrpc: '2.0', id, method }
        : { jsonrpc: '2.0', id, method, params };
    return new Promise<RequestResult<M>>((resolve, reject) => {
      this.pending.set(id, {
        method,
        resolve: (result) => resolve(result as RequestResult<M>),
        reject,
      });
      try {
        this.write(encodeLine(message));
      } catch (error) {
        this.pending.delete(id);
        reject(error instanceof Error ? error : new Error(String(error)));
      }
    });
  }

  get pendingCount(): number {
    return this.pending.size;
  }

  handleLine(line: string): void {
    let message: unknown;
    try {
      message = JSON.parse(line);
    } catch {
      this.events.onProtocolError('Строка не разбирается как JSON', line);
      return;
    }
    if (!isObject(message) || message['jsonrpc'] !== '2.0') {
      this.events.onProtocolError('Сообщение не по JSON-RPC 2.0', line);
      return;
    }
    const id = message['id'];
    if (id === undefined || id === null) {
      if (typeof message['method'] === 'string') {
        this.events.onNotification({
          method: message['method'],
          params: message['params'],
        } as Notification);
      } else {
        this.events.onProtocolError('Ответ без id', line);
      }
      return;
    }
    const pending = typeof id === 'number' ? this.pending.get(id) : undefined;
    if (pending === undefined) {
      this.events.onProtocolError(`Ответ на неизвестный запрос ${JSON.stringify(id)}`, line);
      return;
    }
    this.pending.delete(id as number);
    if (isObject(message['error'])) {
      pending.reject(new HarnessRpcError(toErrorObject(message['error'])));
    } else {
      pending.resolve(message['result']);
    }
  }

  /** Fails every request still waiting for an answer, e.g. when the process exits. */
  rejectAll(reason: string): void {
    const error = new HarnessRpcError({ code: RpcErrorCode.PROCESS_EXITED, message: reason });
    const waiting = [...this.pending.values()];
    this.pending.clear();
    for (const pending of waiting) {
      pending.reject(error);
    }
  }
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function toErrorObject(error: Record<string, unknown>): RpcErrorObject {
  const code = typeof error['code'] === 'number' ? error['code'] : RpcErrorCode.INTERNAL_ERROR;
  const message = typeof error['message'] === 'string' ? error['message'] : 'Неизвестная ошибка';
  const data = error['data'];
  if (isObject(data) && typeof data['harnessCode'] === 'string') {
    return { code, message, data: { harnessCode: data['harnessCode'] } };
  }
  return { code, message };
}
