package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetSubAgentHistoryQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionAgentHistoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code session.agentHistory}: what an agent did for a stored chat, so the client can show it
 * again; empty without a record.
 */
@Component
public class SessionAgentHistoryMethod implements RpcMethod {

  private final GetSubAgentHistoryQuery getSubAgentHistoryQuery;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param getSubAgentHistoryQuery stored records
   * @param mapper converts params and results
   */
  public SessionAgentHistoryMethod(
      GetSubAgentHistoryQuery getSubAgentHistoryQuery, RpcMapper mapper) {
    this.getSubAgentHistoryQuery = getSubAgentHistoryQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.agentHistory";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionAgentHistoryParams request = params.read(SessionAgentHistoryParams.class);
    return mapper.toSessionHistoryResult(getSubAgentHistoryQuery.execute(
        mapper.toSubAgentHistoryCriteria(
            mapper.toSessionId(RpcParams.required(request.sessionId(), "sessionId")),
            RpcParams.required(request.subagentId(), "subagentId"))));
  }
}
