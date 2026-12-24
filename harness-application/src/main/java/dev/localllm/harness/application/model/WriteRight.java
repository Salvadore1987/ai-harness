package dev.localllm.harness.application.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.jspecify.annotations.Nullable;

/**
 * The right to change files that the agents of one tree share. An agent that has it shares it
 * with the agents it called, since it waits for them itself; so the holders always are one
 * branch of the tree, and of the agents side by side only one writes. Otherwise the right goes to
 * the agents in the order of their requests.
 */
public final class WriteRight {

  private final List<Request> waiting = new ArrayList<>();
  /** From the caller to the called one. */
  private final List<Request> holders = new ArrayList<>();

  /**
   * Asks for the right.
   *
   * @param writer who asks
   * @return the request, to be given back to {@link #giveBack} in any case
   */
  public synchronized Request request(Writer writer) {
    Request request = new Request(writer);
    holders.stream().map(Request::writer).filter(holder -> !writer.isCalledBy(holder))
        .map(Writer::name).forEach(request.before::add);
    waiting.add(request);
    grant();
    return request;
  }

  /**
   * Tells who changes files now, if a request still waits.
   *
   * @param request the request
   * @return the name; empty if the request does not wait
   */
  public synchronized Optional<String> holder(Request request) {
    return request.granted.isDone() ? Optional.empty()
        : Optional.of(holders.getLast().writer.name());
  }

  /**
   * Withdraws a request, or passes the right on if it was granted.
   *
   * @param request the request
   */
  public synchronized void giveBack(Request request) {
    request.granted.cancel(false);
    waiting.remove(request);
    holders.remove(request);
    grant();
  }

  /** An agent called by the holder goes first: the holder does not end before it. */
  private void grant() {
    for (Request next : List.copyOf(waiting)) {
      if (holders.stream().allMatch(holder -> next.writer.isCalledBy(holder.writer))) {
        waiting.remove(next);
        if (next.granted.complete(List.copyOf(next.before))) {
          holders.add(next);
          waiting.forEach(other -> other.before.add(next.writer.name()));
        }
      }
    }
  }

  /** An agent that may ask for the right; two calls of the same agent are two writers. */
  public static final class Writer {

    private final String name;
    private final @Nullable Writer caller;

    /**
     * Creates the writer.
     *
     * @param name name of the agent
     * @param caller the agent that called it, {@code null} if none did
     */
    public Writer(String name, @Nullable Writer caller) {
      this.name = name;
      this.caller = caller;
    }

    private String name() {
      return name;
    }

    private boolean isCalledBy(Writer other) {
      return caller != null && (caller == other || caller.isCalledBy(other));
    }
  }

  /** A request for the right. */
  public static final class Request {

    private final Writer writer;
    private final Set<String> before = new LinkedHashSet<>();
    private final CompletableFuture<List<String>> granted = new CompletableFuture<>();

    private Request(Writer writer) {
      this.writer = writer;
    }

    private Writer writer() {
      return writer;
    }

    /**
     * Tells when the right is there.
     *
     * @return completed with the names of those who had it during the wait
     */
    public CompletableFuture<List<String>> granted() {
      return granted;
    }
  }
}
