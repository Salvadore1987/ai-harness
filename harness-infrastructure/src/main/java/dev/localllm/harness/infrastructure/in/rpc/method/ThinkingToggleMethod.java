package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ThinkingToggleResult;
import dev.localllm.harness.application.port.in.ToggleThinkingUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ThinkingToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code thinking.toggle}: turns thinking on or off for the next turns; turning it on needs a
 * model that can think.
 */
@Component
public class ThinkingToggleMethod implements RpcMethod {

  private final ToggleThinkingUseCase toggleThinkingUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param toggleThinkingUseCase checks the model
   * @param connection conversation of the client
   * @param mapper converts params and results
   */
  public ThinkingToggleMethod(
      ToggleThinkingUseCase toggleThinkingUseCase, RpcConnection connection, RpcMapper mapper) {
    this.toggleThinkingUseCase = toggleThinkingUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "thinking.toggle";
  }

  @Override
  public Object invoke(RpcParams params) {
    boolean enabled =
        RpcParams.required(params.read(ThinkingToggleParams.class).enabled(), "enabled");
    return connection.withIdleSession(name(), current -> {
      ThinkingToggleResult result =
          toggleThinkingUseCase.execute(mapper.toToggleThinkingCommand(current, enabled));
      current.setThinkingEnabled(result.enabled());
      return mapper.toThinkingResult(result);
    });
  }
}
