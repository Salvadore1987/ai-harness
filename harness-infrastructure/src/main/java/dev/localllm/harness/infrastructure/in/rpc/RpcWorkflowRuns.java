package dev.localllm.harness.infrastructure.in.rpc;

import java.time.Duration;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.port.in.CancelWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.ExecuteWorkflowRunUseCase;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcErrorReporter;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * Executes the workflow runs of the desktop client, one at a time.
 *
 * <p>{@code workflow.run.start}, {@code resume} and {@code decide} only prepare a run and answer;
 * the run executes on its own virtual thread after that answer is written, so no notification
 * can overtake it. The snapshot that stops the run is sent after the run has freed the process.
 */
@Component
public class RpcWorkflowRuns {

  private static final Logger log = LoggerFactory.getLogger(RpcWorkflowRuns.class);
  private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

  private final RpcConnection connection;
  private final ExecuteWorkflowRunUseCase executeUseCase;
  private final CancelWorkflowRunUseCase cancelUseCase;
  private final RpcWorkflowOutputAdapter output;
  private final RpcNotifier notifier;
  private final RpcErrorReporter errorReporter;
  private final RpcWorkflowMapper mapper;

  private @Nullable WorkflowRunId pending;
  private @Nullable WorkflowRunId running;
  private @Nullable Thread runningThread;

  /**
   * Creates the runner.
   *
   * @param connection refuses turns while a run executes
   * @param executeUseCase executes a prepared run
   * @param cancelUseCase stops a run
   * @param output sends the snapshot that stops a run
   * @param notifier reports a run that broke off
   * @param errorReporter describes its failure
   * @param mapper builds the commands
   */
  public RpcWorkflowRuns(RpcConnection connection, ExecuteWorkflowRunUseCase executeUseCase,
      CancelWorkflowRunUseCase cancelUseCase, RpcWorkflowOutputAdapter output,
      RpcNotifier notifier, RpcErrorReporter errorReporter, RpcWorkflowMapper mapper) {
    this.connection = connection;
    this.executeUseCase = executeUseCase;
    this.cancelUseCase = cancelUseCase;
    this.output = output;
    this.notifier = notifier;
    this.errorReporter = errorReporter;
    this.mapper = mapper;
  }

  /**
   * Prepares a run; {@link #startPrepared} executes it.
   *
   * @param method name of the method, for the error
   * @param prepare stores the run under its lock
   * @param id the run of the result
   * @param <T> result of the preparation
   * @return result of the preparation
   * @throws dev.localllm.harness.application.exception.TurnInProgressException if a turn runs
   * @throws WorkflowRunInProgressException if another run executes
   */
  public <T> T prepare(String method, Supplier<T> prepare, Function<T, WorkflowRunId> id) {
    connection.beginRun(method);
    try {
      T result = prepare.get();
      synchronized (this) {
        pending = id.apply(result);
      }
      return result;
    } catch (RuntimeException e) {
      connection.endRun();
      throw e;
    }
  }

  /**
   * Executes the prepared run, if there is one.
   */
  public synchronized void startPrepared() {
    WorkflowRunId id = pending;
    if (id == null) {
      return;
    }
    pending = null;
    running = id;
    runningThread = Thread.ofVirtual().name("rpc-workflow-" + id).start(() -> execute(id));
  }

  /**
   * Stops a run that executes or waits for a decision.
   *
   * @param id the run
   * @return whether it executed or waited
   */
  public boolean cancel(WorkflowRunId id) {
    return cancelUseCase.execute(mapper.toCancelCommand(id));
  }

  /**
   * Stops the executing run and waits for it, for {@code shutdown} and the end of the input.
   */
  public void cancelAndAwait() {
    WorkflowRunId id;
    Thread thread;
    synchronized (this) {
      id = running;
      thread = runningThread;
    }
    if (id == null || thread == null) {
      return;
    }
    cancel(id);
    try {
      if (!thread.join(STOP_TIMEOUT)) {
        log.warn("Workflow run {} did not stop in {}", id, STOP_TIMEOUT);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void execute(WorkflowRunId id) {
    String failure = null;
    try {
      executeUseCase.execute(mapper.toExecuteCommand(id));
    } catch (RuntimeException e) {
      failure = errorReporter.toError(e).message();
    } finally {
      synchronized (this) {
        running = null;
        runningThread = null;
      }
      connection.endRun();
    }
    if (failure != null) {
      notifier.log(RpcNotifier.WARN, "Запуск " + id + " прерван: " + failure);
    }
    output.sendStopped();
  }
}
