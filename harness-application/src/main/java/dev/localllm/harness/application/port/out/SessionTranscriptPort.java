package dev.localllm.harness.application.port.out;

import java.util.List;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;

/**
 * Reads everything stored about a session, including what the model no longer sees.
 */
public interface SessionTranscriptPort {

  /**
   * Reads the entries of a session in the order the session went; reasoning precedes the
   * assistant message it led to.
   *
   * @param sessionId session to read
   * @return transcript entries, empty for an unknown session
   */
  List<TranscriptEntry> read(SessionId sessionId);
}
