package dev.localllm.harness.infrastructure.in.rpc;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.port.in.SwitchModelUseCase;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Applies a model and a mode to a conversation the way the REPL does: a model that cannot think
 * turns thinking off, a model without tools turns the agent mode back to chat.
 */
@Component
public class RpcSessionSettings {

  private final SwitchModelUseCase switchModelUseCase;
  private final RpcMapper mapper;

  /**
   * Creates the settings helper.
   *
   * @param switchModelUseCase validates a model of the provider
   * @param mapper builds the command
   */
  public RpcSessionSettings(SwitchModelUseCase switchModelUseCase, RpcMapper mapper) {
    this.switchModelUseCase = switchModelUseCase;
    this.mapper = mapper;
  }

  /**
   * Validates a model of the provider of the state and applies it with its capabilities.
   *
   * @param state conversation to change
   * @param model requested model tag
   */
  public void selectModel(SessionState state, String model) {
    ModelSummaryResult selected =
        switchModelUseCase.execute(mapper.toSwitchModelCommand(state, model));
    state.applyModel(selected);
    if (state.getMode() == SessionMode.AGENT && !state.isToolsSupported()) {
      state.setMode(SessionMode.CHAT);
    }
  }

  /**
   * Changes the mode; the agent mode needs a model that can call tools.
   *
   * @param state conversation to change
   * @param mode requested mode
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for the agent mode on a
   *     model without tools
   */
  public void selectMode(SessionState state, SessionMode mode) {
    if (mode == SessionMode.AGENT && !state.isToolsSupported()) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Модель " + state.getModel() + " не поддерживает инструменты; режим agent недоступен",
          null);
    }
    state.setMode(mode);
  }
}
