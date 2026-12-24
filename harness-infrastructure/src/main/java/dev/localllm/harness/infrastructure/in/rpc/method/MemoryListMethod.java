package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListMemoryQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryListParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code memory.list}: lists the memory of a session, or the whole memory.
 */
@Component
public class MemoryListMethod implements RpcMethod {

  private final ListMemoryQuery listMemoryQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listMemoryQuery lists the entries
   * @param connection tells whether the client can show the memory of agents
   * @param mapper converts params and results
   */
  public MemoryListMethod(
      ListMemoryQuery listMemoryQuery, RpcConnection connection, RpcMapper mapper) {
    this.connection = connection;
    this.listMemoryQuery = listMemoryQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    MemoryListParams request = params.read(MemoryListParams.class);
    Path cwd = request.cwd() == null ? null : RpcParams.directory(request.cwd());
    return mapper.toMemoryListResult(
        listMemoryQuery.execute(mapper.toListMemoryCriteria(cwd)),
        connection.isAgentsShown());
  }
}
