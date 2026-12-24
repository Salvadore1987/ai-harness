package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.SetAgentParallelUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentParallelDto;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.parallel.set}: how many agents of a turn may work at a time, for the whole process
 * from the next turn on.
 */
@Component
public class AgentParallelSetMethod implements RpcMethod {

  private final SetAgentParallelUseCase setAgentParallelUseCase;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param setAgentParallelUseCase changes the limit
   * @param mapper converts params and results
   */
  public AgentParallelSetMethod(
      SetAgentParallelUseCase setAgentParallelUseCase, RpcAgentMapper mapper) {
    this.setAgentParallelUseCase = setAgentParallelUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.parallel.set";
  }

  @Override
  public Object invoke(RpcParams params) {
    int maxParallel = RpcParams.required(
        params.read(AgentParallelDto.class).maxParallel(), "maxParallel");
    try {
      return mapper.toParallelDto(
          setAgentParallelUseCase.execute(mapper.toSetParallelCommand(maxParallel)));
    } catch (IllegalArgumentException e) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Агентов одновременно может быть от 1 до 16, а не " + maxParallel, null);
    }
  }
}
