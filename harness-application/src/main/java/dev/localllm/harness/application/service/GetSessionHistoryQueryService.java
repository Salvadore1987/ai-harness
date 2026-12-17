package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.SessionHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.port.in.GetSessionHistoryQuery;
import dev.localllm.harness.application.port.out.ConversationPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;

/**
 * Reads the stored messages of a session; system messages, including a compaction summary, stay
 * hidden.
 */
public class GetSessionHistoryQueryService implements GetSessionHistoryQuery {

  private final SessionCatalogPort sessionCatalogPort;
  private final ConversationPort conversationPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort tells whether the session is stored
   * @param conversationPort stored messages
   * @param mapper converts messages into results
   */
  public GetSessionHistoryQueryService(SessionCatalogPort sessionCatalogPort,
      ConversationPort conversationPort, TurnApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.conversationPort = conversationPort;
    this.mapper = mapper;
  }

  @Override
  public List<HistoryMessageResult> execute(SessionHistoryCriteria criteria) {
    if (sessionCatalogPort.find(criteria.sessionId()).isEmpty()) {
      throw new SessionNotFoundException(criteria.sessionId().toString());
    }
    return conversationPort.history(criteria.sessionId()).stream()
        .filter(message -> message.role() != Role.SYSTEM)
        .map(mapper::toHistoryMessage)
        .toList();
  }
}
