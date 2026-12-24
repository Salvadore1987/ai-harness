package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.AgentAutostartResult;
import dev.localllm.harness.application.port.in.ToggleAgentAutostartUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentAutostartDto;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.autostart.toggle}: whether agents the model chose start without a question in the
 * current session. A resumed session keeps the switch.
 */
@Component
public class AgentAutostartToggleMethod implements RpcMethod {

  private final ToggleAgentAutostartUseCase toggleAutostartUseCase;
  private final RpcConnection connection;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param toggleAutostartUseCase stores the switch
   * @param connection current session
   * @param mapper converts params and results
   */
  public AgentAutostartToggleMethod(
      ToggleAgentAutostartUseCase toggleAutostartUseCase,
      RpcConnection connection,
      RpcAgentMapper mapper) {
    this.toggleAutostartUseCase = toggleAutostartUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.autostart.toggle";
  }

  @Override
  public Object invoke(RpcParams params) {
    boolean enabled =
        RpcParams.required(params.read(AgentAutostartDto.class).enabled(), "enabled");
    return connection.withIdleSession(name(), current -> {
      AgentAutostartResult result = toggleAutostartUseCase.execute(
          mapper.toToggleAutostartCommand(current, enabled));
      current.setAgentAutostart(result.enabled());
      return mapper.toAutostartDto(result);
    });
  }
}
