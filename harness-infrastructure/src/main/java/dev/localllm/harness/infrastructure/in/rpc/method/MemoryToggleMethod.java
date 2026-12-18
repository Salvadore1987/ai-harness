package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.port.in.ToggleMemoryUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code memory.toggle}: switches the long-term memory of the current session; the entries
 * stay. A resumed session keeps the switch.
 */
@Component
public class MemoryToggleMethod implements RpcMethod {

  private final ToggleMemoryUseCase toggleMemoryUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param toggleMemoryUseCase stores the switch
   * @param connection current session
   * @param mapper converts params and results
   */
  public MemoryToggleMethod(
      ToggleMemoryUseCase toggleMemoryUseCase, RpcConnection connection, RpcMapper mapper) {
    this.toggleMemoryUseCase = toggleMemoryUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "memory.toggle";
  }

  @Override
  public Object invoke(RpcParams params) {
    boolean enabled =
        RpcParams.required(params.read(MemoryToggleParams.class).enabled(), "enabled");
    return connection.withIdleSession(name(), current -> {
      MemoryToggleResult result =
          toggleMemoryUseCase.execute(mapper.toToggleMemoryCommand(current, enabled));
      current.setMemoryEnabled(result.enabled());
      return mapper.toMemoryToggleDto(result);
    });
  }
}
