package dev.localllm.harness.application.model;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;

/**
 * Permits given out in the order of the requests. A request is a future, so that whoever waits
 * for it can cancel it.
 */
public final class Permits {

  private final Deque<CompletableFuture<Void>> waiting = new ArrayDeque<>();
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
   * @return completed with the permit; to be given back to {@link #giveBack} in any case
   */
  public synchronized CompletableFuture<Void> request() {
    CompletableFuture<Void> granted = new CompletableFuture<>();
    if (free > 0) {
      free--;
      granted.complete(null);
    } else {
      waiting.add(granted);
    }
    return granted;
  }

  /**
   * Withdraws a request, or passes its permit on to the next one if it was granted.
   *
   * @param request the request, given back once
   */
  public synchronized void giveBack(CompletableFuture<Void> request) {
    if (request.cancel(false)) {
      return;
    }
    CompletableFuture<Void> next = waiting.poll();
    while (next != null) {
      if (next.complete(null)) {
        return;
      }
      next = waiting.poll();
    }
    free++;
  }
}
