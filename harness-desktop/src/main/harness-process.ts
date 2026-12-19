import { spawn, type ChildProcessWithoutNullStreams } from 'node:child_process';
import {
  HarnessRpcError,
  PROTOCOL_VERSION,
  RpcErrorCode,
  protocolMajor,
  type HarnessStatus,
  type Notification,
  type RequestMethod,
  type RequestParams,
  type RequestResult,
} from '../shared/protocol';
import { NdjsonDecoder, redactSecrets } from './ndjson';
import { RpcClient } from './rpc-client';

export interface HarnessProcessOptions {
  /** Executable to run; `serve --stdio` is appended to `args`. */
  command: string;
  args?: string[];
  env: NodeJS.ProcessEnv;
  cwd?: string;
  /** Sent in `initialize`, e.g. `harness-desktop 0.1.0`. */
  clientName: string;
  /** Crashes tolerated within `restartWindowMs` before giving up. */
  maxRestarts?: number;
  restartWindowMs?: number;
  restartDelayMs?: number;
  /** How long `stop()` waits for a graceful exit before killing the process. */
  shutdownTimeoutMs?: number;
}

export interface HarnessProcessEvents {
  onNotification: (notification: Notification) => void;
  onStatus: (status: HarnessStatus) => void;
  /** Diagnostics for the developer log; never shown as protocol data. */
  onDiagnostic?: (message: string) => void;
}

const STDERR_LIMIT = 16 * 1024;

/**
 * Owns the `harness serve --stdio` child process: spawns it, speaks NDJSON JSON-RPC,
 * initializes the connection, restarts it after a crash and shuts it down gracefully.
 */
export class HarnessProcess {
  private readonly options: Required<Omit<HarnessProcessOptions, 'cwd'>> & { cwd?: string };
  private child: ChildProcessWithoutNullStreams | null = null;
  private client: RpcClient | null = null;
  private current: HarnessStatus = { state: 'stopped' };
  private stderr = '';
  private crashes: number[] = [];
  private stopping = false;
  private restartTimer: NodeJS.Timeout | null = null;
  private exited: Promise<void> = Promise.resolve();

  constructor(
    options: HarnessProcessOptions,
    private readonly events: HarnessProcessEvents,
  ) {
    this.options = {
      args: [],
      maxRestarts: 3,
      restartWindowMs: 60_000,
      restartDelayMs: 1_000,
      shutdownTimeoutMs: 5_000,
      ...options,
    };
  }

  get status(): HarnessStatus {
    return this.current;
  }

  get command(): string {
    return this.options.command;
  }

  /** Executable for the next start; the running process is left alone until `restart()`. */
  setCommand(command: string): void {
    this.options.command = command;
  }

  /** Spawns the process and runs `initialize`; resolves once it is ready or has failed. */
  async start(): Promise<void> {
    if (this.child !== null) {
      return;
    }
    this.stopping = false;
    this.stderr = '';
    if (this.current.state !== 'restarting') {
      this.setStatus({ state: 'starting' });
    }

    const child = spawn(this.options.command, [...this.options.args, 'serve', '--stdio'], {
      env: this.options.env,
      cwd: this.options.cwd,
      stdio: ['pipe', 'pipe', 'pipe'],
    });
    const decoder = new NdjsonDecoder();
    const client = new RpcClient(
      (line) => {
        child.stdin.write(line);
      },
      {
        onNotification: (notification) => this.events.onNotification(notification),
        onProtocolError: (message, line) =>
          this.events.onDiagnostic?.(`${message}: ${redactSecrets(line).slice(0, 200)}`),
      },
    );
    this.child = child;
    this.client = client;

    child.stdout.on('data', (chunk: Buffer) => {
      for (const line of decoder.push(chunk)) {
        client.handleLine(line);
      }
    });
    child.stderr.on('data', (chunk: Buffer) => {
      this.stderr = (this.stderr + chunk.toString('utf-8')).slice(-STDERR_LIMIT);
    });
    // EPIPE when the process dies mid-write surfaces through 'exit'; nothing to do here.
    child.stdin.on('error', () => undefined);

    this.exited = new Promise<void>((resolve) => {
      let spawnError: Error | null = null;
      child.on('error', (error) => {
        spawnError = error;
      });
      child.on('close', (code, signal) => {
        this.onExit(child, client, code, signal, spawnError);
        resolve();
      });
    });

    try {
      const info = await client.request('initialize', {
        protocolVersion: PROTOCOL_VERSION,
        client: this.options.clientName,
      });
      if (this.child !== child) {
        return;
      }
      if (protocolMajor(info.protocolVersion) !== protocolMajor(PROTOCOL_VERSION)) {
        this.setStatus({
          state: 'failed',
          reason:
            `Harness работает с протоколом ${info.protocolVersion}, приложению нужен ` +
            `${PROTOCOL_VERSION}. Обновите harness или приложение`,
          stderr: this.stderr,
        });
        await this.terminate(child);
        return;
      }
      this.setStatus({ state: 'ready', info });
    } catch (error) {
      if (this.child !== child) {
        return;
      }
      if (error instanceof HarnessRpcError && error.code === RpcErrorCode.PROCESS_EXITED) {
        // onExit has already decided between restart and failure.
        return;
      }
      const reason = error instanceof Error ? error.message : String(error);
      this.setStatus({ state: 'failed', reason, stderr: this.stderr });
      await this.terminate(child);
    }
  }

  request<M extends RequestMethod>(method: M, params: RequestParams<M>): Promise<RequestResult<M>> {
    if (this.current.state !== 'ready' || this.client === null) {
      return Promise.reject(
        new HarnessRpcError({
          code: RpcErrorCode.PROCESS_EXITED,
          message: 'Harness не запущен',
        }),
      );
    }
    return this.client.request(method, params);
  }

  /** Sends `shutdown`, waits for the exit and kills the process if it does not leave in time. */
  async stop(): Promise<void> {
    this.stopping = true;
    this.clearRestartTimer();
    const child = this.child;
    const client = this.client;
    if (child === null || client === null) {
      this.setStatus({ state: 'stopped' });
      return;
    }
    if (this.current.state === 'ready') {
      await withTimeout(
        client.request('shutdown', undefined).catch(() => undefined),
        this.options.shutdownTimeoutMs,
      );
    }
    await this.terminate(child);
  }

  /** Stops the process if needed, forgets earlier crashes and starts again. */
  async restart(): Promise<void> {
    await this.stop();
    this.crashes = [];
    await this.start();
  }

  private async terminate(child: ChildProcessWithoutNullStreams): Promise<void> {
    if (this.child !== child) {
      return;
    }
    const exited = this.exited;
    child.stdin.end();
    if (await withTimeout(exited, this.options.shutdownTimeoutMs)) {
      return;
    }
    child.kill('SIGTERM');
    if (await withTimeout(exited, this.options.shutdownTimeoutMs)) {
      return;
    }
    child.kill('SIGKILL');
    await exited;
  }

  private onExit(
    child: ChildProcessWithoutNullStreams,
    client: RpcClient,
    code: number | null,
    signal: NodeJS.Signals | null,
    spawnError: Error | null,
  ): void {
    if (this.child !== child) {
      return;
    }
    this.child = null;
    this.client = null;
    const reason =
      spawnError !== null
        ? `Не удалось запустить ${this.options.command}: ${spawnError.message}`
        : `Harness завершился (${signal !== null ? `сигнал ${signal}` : `код ${String(code)}`})`;
    client.rejectAll(reason);

    if (this.stopping) {
      this.setStatus({ state: 'stopped' });
      return;
    }
    if (this.current.state === 'failed') {
      return;
    }
    if (spawnError !== null) {
      this.setStatus({ state: 'failed', reason, stderr: this.stderr });
      return;
    }
    const now = Date.now();
    this.crashes = [...this.crashes.filter((t) => now - t < this.options.restartWindowMs), now];
    if (this.crashes.length > this.options.maxRestarts) {
      this.setStatus({ state: 'failed', reason, stderr: this.stderr });
      return;
    }
    this.setStatus({ state: 'restarting', attempt: this.crashes.length, stderr: this.stderr });
    this.restartTimer = setTimeout(() => {
      this.restartTimer = null;
      void this.start();
    }, this.options.restartDelayMs);
  }

  private clearRestartTimer(): void {
    if (this.restartTimer !== null) {
      clearTimeout(this.restartTimer);
      this.restartTimer = null;
    }
  }

  private setStatus(status: HarnessStatus): void {
    this.current = status;
    this.events.onStatus(status);
  }
}

/** Resolves `true` if `promise` settles within `ms`, `false` otherwise. */
async function withTimeout(promise: Promise<unknown>, ms: number): Promise<boolean> {
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<false>((resolve) => {
    timer = setTimeout(() => resolve(false), ms);
  });
  try {
    return await Promise.race([promise.then(() => true as const), timeout]);
  } finally {
    clearTimeout(timer);
  }
}
