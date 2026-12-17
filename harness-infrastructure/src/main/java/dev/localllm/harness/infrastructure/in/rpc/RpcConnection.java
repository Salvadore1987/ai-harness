package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * State of the connection with the desktop client: whether it has initialized and the
 * conversation it drives. One harness process serves one client (ADR-007).
 *
 * <p>Requests run concurrently, so every read and change of the conversation goes through
 * {@link #withState} or {@link #withSession}, one at a time. A method that changes the state
 * works on a copy and installs it with {@link #replaceState} only when every step has succeeded.
 */
@Component
public class RpcConnection {

  private final ReentrantLock lock = new ReentrantLock();
  private volatile boolean initialized;
  private SessionState state;

  /**
   * Creates the connection state; the conversation starts in the working directory of the
   * process with the configured model and thinking.
   *
   * @param properties default model and thinking of a new conversation
   */
  public RpcConnection(HarnessProperties properties) {
    this.state =
        new SessionState(properties.model(), properties.thinking().enabled(), Path.of(""));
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
   * Runs an action on the conversation, no other request touches it meanwhile.
   *
   * @param action reads or changes the state
   * @param <T> result type
   * @return result of the action
   */
  public <T> T withState(Function<SessionState, T> action) {
    lock.lock();
    try {
      return action.apply(state);
    } finally {
      lock.unlock();
    }
  }

  /**
   * Runs an action on the conversation that needs a current session.
   *
   * @param method name of the method, for the error
   * @param action reads or changes the state
   * @param <T> result type
   * @return result of the action
   * @throws NoActiveSessionException before {@code session.start} or {@code session.resume}
   */
  public <T> T withSession(String method, Function<SessionState, T> action) {
    return withState(current -> {
      if (current.getSessionId() == null) {
        throw new NoActiveSessionException(method);
      }
      return action.apply(current);
    });
  }

  /**
   * Installs a changed copy of the conversation; call it inside {@link #withState}.
   *
   * @param next the new state
   */
  public void replaceState(SessionState next) {
    lock.lock();
    try {
      state = next;
    } finally {
      lock.unlock();
    }
  }
}
