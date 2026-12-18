package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.UpdateMemoryUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryUpdateParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code memory.update}: changes the text of a memory entry.
 */
@Component
public class MemoryUpdateMethod implements RpcMethod {

  private final UpdateMemoryUseCase updateMemoryUseCase;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param updateMemoryUseCase changes the entry
   * @param mapper converts params and results
   */
  public MemoryUpdateMethod(UpdateMemoryUseCase updateMemoryUseCase, RpcMapper mapper) {
    this.updateMemoryUseCase = updateMemoryUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.update";
  }

  @Override
  public Object invoke(RpcParams params) {
    MemoryUpdateParams request = params.read(MemoryUpdateParams.class);
    return mapper.toMemoryEntryDto(updateMemoryUseCase.execute(mapper.toUpdateMemoryCommand(
        RpcParams.required(request.id(), "id"), RpcParams.required(request.text(), "text"))));
  }
}
