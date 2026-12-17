package dev.localllm.harness.infrastructure.in.rpc;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes protocol messages to the client, one JSON document per line.
 *
 * <p>Writes are serialized: responses and notifications from different threads never mix
 * within a line.
 */
@Component
public class NdjsonWriter {

  private static final int NEWLINE = '\n';

  private final JsonMapper jsonMapper;
  private @Nullable OutputStream output;

  /**
   * Creates the writer.
   *
   * @param jsonMapper mapper of the protocol
   */
  public NdjsonWriter(@Qualifier("rpcJsonMapper") JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  /**
   * Directs the messages to the client stream.
   *
   * @param stream stream the client reads
   */
  public synchronized void attach(OutputStream stream) {
    this.output = stream;
  }

  /**
   * Writes one message and flushes it.
   *
   * @param message response or notification
   */
  public synchronized void send(Object message) {
    OutputStream stream = output;
    if (stream == null) {
      throw new IllegalStateException("No client stream is attached");
    }
    byte[] json = jsonMapper.writeValueAsBytes(message);
    try {
      stream.write(json);
      stream.write(NEWLINE);
      stream.flush();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write to the client", e);
    }
  }
}
