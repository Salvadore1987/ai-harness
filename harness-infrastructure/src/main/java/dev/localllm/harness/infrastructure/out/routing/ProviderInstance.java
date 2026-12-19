package dev.localllm.harness.infrastructure.out.routing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * A provider of the registry with the calls running on it, so that a replaced provider is closed
 * only after its last call, such as a streaming turn, has ended.
 */
final class ProviderInstance {

  private static final Logger log = LoggerFactory.getLogger(ProviderInstance.class);

  private final LlmProviderAdapters adapters;
  private int calls;
  private boolean retired;
  private boolean closed;

  ProviderInstance(LlmProviderAdapters adapters) {
    this.adapters = adapters;
  }

  LlmProviderAdapters adapters() {
    return adapters;
  }

  /**
   * Starts a call on the provider.
   *
   * @return {@code false} if the provider is already closed and the call must look it up again
   */
  synchronized boolean acquire() {
    if (closed) {
      return false;
    }
    calls++;
    return true;
  }

  /** Ends a call; the last call on a replaced provider closes it. */
  void release() {
    boolean close;
    synchronized (this) {
      calls--;
      close = retired && calls == 0 && !closed;
      closed |= close;
    }
    if (close) {
      closeQuietly();
    }
  }

  /** Marks the provider replaced; it is closed now, or after the calls running on it. */
  void retire() {
    boolean close;
    synchronized (this) {
      retired = true;
      close = calls == 0 && !closed;
      closed |= close;
    }
    if (close) {
      closeQuietly();
    }
  }

  private void closeQuietly() {
    try {
      adapters.close();
    } catch (RuntimeException e) {
      log.warn("Cannot close the replaced provider {}: {}", adapters.provider(), e.getMessage());
    }
  }
}
