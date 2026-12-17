package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.SessionHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;

/**
 * Reads the messages of a stored session, for a client that shows the conversation again.
 */
public interface GetSessionHistoryQuery {

  /**
   * Returns the messages in order, without system messages.
   *
   * @param criteria the session
   * @return messages, oldest first
   * @throws dev.localllm.harness.application.exception.SessionNotFoundException if no such
   *     session is stored
   */
  List<HistoryMessageResult> execute(SessionHistoryCriteria criteria);
}
