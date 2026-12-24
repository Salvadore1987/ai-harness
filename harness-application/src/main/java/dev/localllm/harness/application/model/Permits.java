package dev.localllm.harness.application.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Permits that the agents of one turn get in the order of their requests. A request is a future,
 * so that whoever waits for it can cancel it.
 */
public final class Permits {

  private final Deque<Request> waiting = new ArrayDeque<>();
  private final List<String> holders = new ArrayList<>();
  private int free;

  /**
   * Creates the permits.
   *
   * @param count how many holders there may be at a time
   */
  public Permits(int count) {
    this.free = count;
  }

  /**
   * Asks for a permit.
   *
   * @param name who asks
   * @return completed with the permit; the value names those who held it during the wait. To be
   *     given back to {@link #giveBack} in any case
   */
  public synchronized CompletableFuture<List<String>> request(String name) {
    CompletableFuture<List<String>> granted = new CompletableFuture<>();
    if (free > 0) {
      free--;
      holders.add(name);
      granted.complete(List.of());
    } else {
      waiting.add(new Request(name, holders.size() - 1, granted));
    }
    return granted;
  }

  /**
   * Tells who got the last permit, if a request still waits.
   *
   * @param request the request
   * @return the name; empty if the request does not wait
   */
  public synchronized Optional<String> holder(CompletableFuture<List<String>> request) {
    return request.isDone() ? Optional.empty() : Optional.of(holders.getLast());
  }

  /**
   * Withdraws a request, or passes its permit on to the next one if it was granted.
   *
   * @param request the request, given back once
   */
  public synchronized void giveBack(CompletableFuture<List<String>> request) {
    if (request.cancel(false)) {
      return;
    }
    Request next = waiting.poll();
    while (next != null) {
      List<String> before = List.copyOf(holders.subList(next.since(), holders.size()));
      if (next.granted().complete(before)) {
        holders.add(next.name());
        return;
      }
      next = waiting.poll();
    }
    free++;
  }

  /**
   * A request that waits.
   *
   * @param name who asks
   * @param since index of the last holder at that moment
   * @param granted completed with the permit
   */
  private record Request(String name, int since, CompletableFuture<List<String>> granted) {
  }
}
