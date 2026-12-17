package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetContextUsageQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code context.usage}: how much of the context budget the current session takes.
 */
@Component
public class ContextUsageMethod implements RpcMethod {

  private final GetContextUsageQuery getContextUsageQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param getContextUsageQuery measures the history
   * @param connection current session
   * @param mapper converts results
   */
  public ContextUsageMethod(
      GetContextUsageQuery getContextUsageQuery, RpcConnection connection, RpcMapper mapper) {
    this.getContextUsageQuery = getContextUsageQuery;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "context.usage";
  }

  @Override
  public Object invoke(RpcParams params) {
    return connection.withSession(name(), current -> mapper.toContextUsageDto(
        getContextUsageQuery.execute(mapper.toContextUsageCriteria(current))));
  }
}
