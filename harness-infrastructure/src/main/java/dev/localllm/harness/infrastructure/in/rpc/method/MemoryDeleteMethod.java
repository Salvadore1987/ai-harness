package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.DeleteMemoryUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code memory.delete}: removes a memory entry.
 */
@Component
public class MemoryDeleteMethod implements RpcMethod {

  private final DeleteMemoryUseCase deleteMemoryUseCase;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteMemoryUseCase removes the entry
   * @param mapper converts params and results
   */
  public MemoryDeleteMethod(DeleteMemoryUseCase deleteMemoryUseCase, RpcMapper mapper) {
    this.deleteMemoryUseCase = deleteMemoryUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    String id = RpcParams.required(params.read(MemoryDeleteParams.class).id(), "id");
    return mapper.toMemoryDeleteResult(
        deleteMemoryUseCase.execute(mapper.toDeleteMemoryCommand(id)));
  }
}
