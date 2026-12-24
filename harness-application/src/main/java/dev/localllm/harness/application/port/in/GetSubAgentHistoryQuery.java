package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.SubAgentHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;

/**
 * Reads what an agent did for a chat, for a client that shows the call again.
 */
public interface GetSubAgentHistoryQuery {

  /**
   * Returns the messages of the agent in order, without system messages.
   *
   * @param criteria the chat and the call
   * @return messages, oldest first; empty if there is no record or it cannot be read
   */
  List<HistoryMessageResult> execute(SubAgentHistoryCriteria criteria);
}
