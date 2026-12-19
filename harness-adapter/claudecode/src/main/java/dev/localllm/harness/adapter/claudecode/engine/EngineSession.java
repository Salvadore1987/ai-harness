package dev.localllm.harness.adapter.claudecode.engine;

import java.io.UncheckedIOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.claudecode.process.ClaudeCodeProcess;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.port.out.ToolServer;

/**
 * The process of one harness session with its MCP server; turns of the session run one after
 * another.
 */
final class EngineSession implements AutoCloseable {

  private static final Logger log = LoggerFactory.getLogger(EngineSession.class);
  private static final String INTERRUPT = "interrupt";

  private final LaunchKey key;
  private final ClaudeCodeProcess process;
  private final @Nullable ToolServer server;
  private final ReentrantLock turn = new ReentrantLock();
  private final AtomicInteger requests = new AtomicInteger();
  private volatile String claudeSessionId;
  private volatile boolean cancelRequested;

  /**
   * Creates the session.
   *
   * @param key what the process was started with
   * @param process the process
   * @param server MCP server of the process, {@code null} without tools
   * @param claudeSessionId Claude Code session of the process
   */
  EngineSession(LaunchKey key, ClaudeCodeProcess process, @Nullable ToolServer server,
      String claudeSessionId) {
    this.key = key;
    this.process = process;
    this.server = server;
    this.claudeSessionId = claudeSessionId;
  }

  LaunchKey key() {
    return key;
  }

  ClaudeCodeProcess process() {
    return process;
  }

  @Nullable ToolServer server() {
    return server;
  }

  ReentrantLock turn() {
    return turn;
  }

  String claudeSessionId() {
    return claudeSessionId;
  }

  void claudeSessionId(String id) {
    if (!id.isBlank()) {
      claudeSessionId = id;
    }
  }

  boolean cancelRequested() {
    return cancelRequested;
  }

  /**
   * Starts a turn without a cancellation left over from the previous one.
   */
  void startTurn() {
    cancelRequested = false;
  }

  /**
   * A new id of a control request of this process.
   *
   * @return request id
   */
  String nextRequestId() {
    return "harness-" + requests.incrementAndGet();
  }

  /**
   * Interrupts the running turn: Claude Code ends it with an interrupted {@code result} and
   * keeps the process.
   *
   * @param writer writes the control request
   */
  void interrupt(StreamJsonWriter writer) {
    cancelRequested = true;
    try {
      process.send(writer.controlRequest(nextRequestId(), INTERRUPT));
    } catch (UncheckedIOException e) {
      // The process has ended; the running turn sees the end of its stream.
      log.debug("claude did not take the interrupt", e);
    }
  }

  @Override
  public void close() {
    try {
      process.close();
    } finally {
      if (server != null) {
        server.close();
      }
    }
  }
}
