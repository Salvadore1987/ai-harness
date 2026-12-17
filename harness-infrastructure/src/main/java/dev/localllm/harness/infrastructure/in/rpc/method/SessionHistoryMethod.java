package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.in.GetSessionHistoryQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionHistoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.history}: messages of a stored session, so the client can show it again.
 */
@Component
public class SessionHistoryMethod implements RpcMethod {

  private final GetSessionHistoryQuery getSessionHistoryQuery;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param getSessionHistoryQuery stored messages
   * @param mapper converts params and results
   */
  public SessionHistoryMethod(GetSessionHistoryQuery getSessionHistoryQuery, RpcMapper mapper) {
    this.getSessionHistoryQuery = getSessionHistoryQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.history";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionId sessionId = mapper.toSessionId(
        RpcParams.required(params.read(SessionHistoryParams.class).sessionId(), "sessionId"));
    return mapper.toSessionHistoryResult(
        getSessionHistoryQuery.execute(mapper.toSessionHistoryCriteria(sessionId)));
  }
}
