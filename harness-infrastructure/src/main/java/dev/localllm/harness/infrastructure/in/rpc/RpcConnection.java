package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * State of the connection with the desktop client: whether it has initialized and the
 * conversation it drives. One harness process serves one client (ADR-007).
 */
@Component
public class RpcConnection {

  private final HarnessProperties properties;
  private volatile boolean initialized;
  private @Nullable SessionState state;

  /**
   * Creates the connection state.
   *
   * @param properties default model and thinking of a new conversation
   */
  public RpcConnection(HarnessProperties properties) {
    this.properties = properties;
  }

  /**
   * Whether {@code initialize} has succeeded.
   *
   * @return initialization flag
   */
  public boolean isInitialized() {
    return initialized;
  }

  /**
   * Records that {@code initialize} has succeeded.
   */
  public void markInitialized() {
    initialized = true;
  }

  /**
   * Conversation the client drives, created on first use in the working directory of the
   * process.
   *
   * @return conversation state
   */
  public synchronized SessionState state() {
    SessionState current = state;
    if (current == null) {
      current = new SessionState(properties.model(), properties.thinking().enabled(), Path.of(""));
      state = current;
    }
    return current;
  }
}
