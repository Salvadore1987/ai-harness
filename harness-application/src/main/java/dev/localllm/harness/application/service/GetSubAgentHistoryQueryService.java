package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.SubAgentHistoryCriteria;
import dev.localllm.harness.application.dto.result.HistoryMessageResult;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.in.GetSubAgentHistoryQuery;
import dev.localllm.harness.application.port.out.SubAgentRecordPort;

/**
 * Reads the record of an agent as {@link GetSessionHistoryQueryService} reads a session.
 */
public class GetSubAgentHistoryQueryService implements GetSubAgentHistoryQuery {

  private final SubAgentRecordPort recordPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param recordPort stored records
   * @param mapper converts messages into results
   */
  public GetSubAgentHistoryQueryService(SubAgentRecordPort recordPort,
      TurnApplicationMapper mapper) {
    this.recordPort = recordPort;
    this.mapper = mapper;
  }

  @Override
  public List<HistoryMessageResult> execute(SubAgentHistoryCriteria criteria) {
    return recordPort.read(criteria.sessionId(), criteria.callId()).stream()
        .filter(TranscriptEntry.Message.class::isInstance)
        .map(entry -> ((TranscriptEntry.Message) entry).message())
        .filter(message -> message.role() != Role.SYSTEM)
        .map(mapper::toHistoryMessage)
        .toList();
  }
}
