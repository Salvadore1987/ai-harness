package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.TurnInProgressException;

import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * State of the connection with the desktop client: whether it has initialized and the
 * conversation it drives. One harness process serves one client (ADR-007).
 *
 * <p>Requests run concurrently, so every read and change of the conversation goes through
 * {@link #withState} or {@link #withSession}, one at a time. A method that changes the state
 * works on a copy and installs it with {@link #replaceState} only when every step has succeeded.
 * While a turn runs, the methods that change the session go through {@link #withIdleState} or
 * {@link #withIdleSession} and are refused. While a workflow run executes, turns are refused,
 * and a run is refused while a turn runs.
 */
@Component
public class RpcConnection {

  private final ReentrantLock lock = new ReentrantLock();
  private volatile boolean initialized;
  private volatile boolean agentsShown;
  private SessionState state;
  private @Nullable String activeTurnId;
  private boolean runExecuting;

  /**
   * Creates the connection state; the conversation starts in the working directory of the
   * process with the configured model and thinking.
   *
   * @param properties default model and thinking of a new conversation
   */
  public RpcConnection(HarnessProperties properties) {
    this.state =
        new SessionState(properties.model(), properties.thinking().enabled(), Path.of(""));
    this.state.setMemoryDefault(properties.memory().enabled());
    this.state.setAgentAutostartDefault(properties.agent().autostart());
    this.state.setKnowledgeDefault(properties.knowledge().enabled());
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
   *
   * @param clientVersion protocol version of the client
   */
  public void markInitialized(String clientVersion) {
    agentsShown = RpcProtocol.knowsAgents(clientVersion);
    initialized = true;
  }

  /**
   * Whether the client can show what an agent did apart from the rest.
   *
   * @return {@code false} for a client older than protocol 4.2
   */
  public boolean isAgentsShown() {
    return agentsShown;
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

  /**
   * Like {@link #withState}, refused while a turn runs.
   *
   * @param method name of the method, for the error
   * @param action changes the state
   * @param <T> result type
   * @return result of the action
   * @throws TurnInProgressException while a turn runs
   */
  public <T> T withIdleState(String method, Function<SessionState, T> action) {
    return withState(current -> {
      requireIdle(method);
      return action.apply(current);
    });
  }

  /**
   * Like {@link #withSession}, refused while a turn runs.
   *
   * @param method name of the method, for the error
   * @param action changes the state
   * @param <T> result type
   * @return result of the action
   * @throws TurnInProgressException while a turn runs
   * @throws NoActiveSessionException before {@code session.start} or {@code session.resume}
   */
  public <T> T withIdleSession(String method, Function<SessionState, T> action) {
    return withSession(method, current -> {
      requireIdle(method);
      return action.apply(current);
    });
  }

  /**
   * Marks a turn as running; call it inside {@link #withSession}.
   *
   * @param turnId id of the turn
   * @throws TurnInProgressException if another turn runs
   * @throws WorkflowRunInProgressException while a workflow run executes
   */
  public void beginTurn(String turnId) {
    lock.lock();
    try {
      requireIdle("turn.send");
      if (runExecuting) {
        throw new WorkflowRunInProgressException("turn.send");
      }
      activeTurnId = turnId;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Marks the running turn as finished.
   */
  public void endTurn() {
    lock.lock();
    try {
      activeTurnId = null;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Marks a workflow run as executing, from its preparation until it stops or waits.
   *
   * @param method name of the method, for the error
   * @throws TurnInProgressException if a turn runs
   * @throws WorkflowRunInProgressException if another run executes
   */
  public void beginRun(String method) {
    lock.lock();
    try {
      requireIdle(method);
      if (runExecuting) {
        throw new WorkflowRunInProgressException(method);
      }
      runExecuting = true;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Marks the executing run as stopped or waiting.
   */
  public void endRun() {
    lock.lock();
    try {
      runExecuting = false;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Id of the running turn.
   *
   * @return turn id, {@code null} when no turn runs
   */
  public @Nullable String activeTurnId() {
    lock.lock();
    try {
      return activeTurnId;
    } finally {
      lock.unlock();
    }
  }

  private void requireIdle(String method) {
    if (activeTurnId != null) {
      throw new TurnInProgressException(method);
    }
  }
}
