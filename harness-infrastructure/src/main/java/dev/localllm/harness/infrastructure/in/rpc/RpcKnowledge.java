package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcNotificationMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * What the {@code knowledge.*} methods share: the directory of a request, the
 * {@code knowledge.changed} notification and the long jobs.
 *
 * <p>A job runs on the thread of its request, next to the other requests, and answers when it is
 * done. The server waits for its requests before it exits, so {@link #stop} interrupts the jobs:
 * otherwise the process would outlive the client for as long as the indexing takes.
 */
@Component
public class RpcKnowledge {

  /** Action of {@code knowledge.changed} for a created, changed or imported collection. */
  public static final String SAVED = "saved";
  /** Action of {@code knowledge.changed} for a removed collection. */
  public static final String DELETED = "deleted";
  /** Action of {@code knowledge.changed} for an indexed collection. */
  public static final String INDEXED = "indexed";

  private final RpcConnection connection;
  private final RpcNotifier notifier;
  private final RpcNotificationMapper notifications;
  private final Set<Thread> jobs = new HashSet<>();
  private boolean stopped;

  /**
   * Creates the helper.
   *
   * @param connection current directory of the client
   * @param notifier sends {@code knowledge.changed}
   * @param notifications builds its params
   */
  public RpcKnowledge(RpcConnection connection, RpcNotifier notifier,
      RpcNotificationMapper notifications) {
    this.connection = connection;
    this.notifier = notifier;
    this.notifications = notifications;
  }

  /**
   * Directory a request is about.
   *
   * @param cwd directory of the request, {@code null} for the current one
   * @return absolute path
   */
  public Path directory(@Nullable String cwd) {
    return cwd == null
        ? connection.withState(SessionState::getWorkingDirectory) : RpcParams.directory(cwd);
  }

  /**
   * Announces a change of a collection.
   *
   * @param collection collection name
   * @param action {@link #SAVED}, {@link #DELETED} or {@link #INDEXED}
   */
  public void changed(String collection, String action) {
    notifier.notify("knowledge.changed", notifications.toKnowledgeChanged(collection, action));
  }

  /**
   * Runs a job that embeds documents.
   *
   * @param job the job
   * @param <T> its result
   * @return its result
   * @throws CancellationException if the server is stopping
   */
  public <T> T run(Supplier<T> job) {
    synchronized (this) {
      if (stopped) {
        throw new CancellationException("The server is stopping");
      }
      jobs.add(Thread.currentThread());
    }
    try {
      return job.get();
    } finally {
      synchronized (this) {
        jobs.remove(Thread.currentThread());
      }
    }
  }

  /**
   * Interrupts the running jobs and refuses new ones.
   */
  public synchronized void stop() {
    stopped = true;
    jobs.forEach(Thread::interrupt);
  }
}
