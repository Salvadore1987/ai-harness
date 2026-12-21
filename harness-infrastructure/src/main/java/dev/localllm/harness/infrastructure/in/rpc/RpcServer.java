package dev.localllm.harness.infrastructure.in.rpc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.dto.RpcRequest;

/**
 * Reads requests line by line and answers them until {@code shutdown} or the end of the input.
 *
 * <p>Each request runs in its own virtual thread, so a long call does not block the next ones.
 * {@code initialize} and {@code shutdown} run on the reading thread: every request after
 * {@code initialize} sees the client initialized, and {@code shutdown} stops the loop. Requests
 * still running when the loop stops are awaited before {@link #serve} returns; when the input
 * ends, the running turn is cancelled and awaited first. The indexing of the knowledge base is
 * stopped in both cases.
 */
@Component
public class RpcServer {

  private static final Logger log = LoggerFactory.getLogger(RpcServer.class);

  private final RpcDispatcher dispatcher;
  private final NdjsonWriter writer;
  private final RpcTurns turns;
  private final RpcWorkflowRuns workflowRuns;
  private final RpcKnowledge knowledge;

  /**
   * Creates the server.
   *
   * @param dispatcher parses and runs requests
   * @param writer writes responses
   * @param turns stopped when the input ends
   * @param workflowRuns stopped when the input ends
   * @param knowledge its jobs are stopped with the loop
   */
  public RpcServer(RpcDispatcher dispatcher, NdjsonWriter writer, RpcTurns turns,
      RpcWorkflowRuns workflowRuns, RpcKnowledge knowledge) {
    this.dispatcher = dispatcher;
    this.writer = writer;
    this.turns = turns;
    this.workflowRuns = workflowRuns;
    this.knowledge = knowledge;
  }

  /**
   * Serves one client.
   *
   * @param input requests, one per line
   * @param output responses, one per line
   * @return process exit code, 0
   */
  public int serve(InputStream input, OutputStream output) {
    writer.attach(output);
    log.info("RPC server started");
    BufferedReader reader =
        new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      try {
        readRequests(reader, executor);
      } finally {
        knowledge.stop();
      }
    } catch (IOException e) {
      log.warn("RPC input failed", e);
    }
    log.info("RPC server stopped");
    return 0;
  }

  private void readRequests(BufferedReader reader, ExecutorService executor)
      throws IOException {
    boolean open = true;
    while (open) {
      String line = reader.readLine();
      if (line == null) {
        log.info("RPC input closed");
        turns.cancelAndAwait();
        workflowRuns.cancelAndAwait();
        open = false;
      } else if (!line.isBlank()) {
        open = handle(line, executor);
      }
    }
  }

  private boolean handle(String line, ExecutorService executor) {
    RpcRequest request;
    try {
      request = dispatcher.parse(line);
    } catch (RpcProtocolException e) {
      writer.send(dispatcher.failure(e.getRequestId(), e));
      return true;
    }
    if (dispatcher.runsOnReader(request)) {
      reply(request);
      return !dispatcher.endsConnection(request);
    }
    executor.execute(() -> reply(request));
    return true;
  }

  private void reply(RpcRequest request) {
    Object response = dispatcher.execute(request);
    try {
      if (request.id() != null) {
        writer.send(response);
      }
    } finally {
      dispatcher.afterResponse(request, response);
    }
  }
}
