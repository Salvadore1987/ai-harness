package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.port.in.SwitchModelUseCase;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Applies a model and a mode to a conversation the way the REPL does: a model that cannot think
 * turns thinking off, a model without tools turns an agent mode back to chat, and a project asks
 * before every change until the user chooses another mode.
 */
@Component
public class RpcSessionSettings {

  private final SwitchModelUseCase switchModelUseCase;
  private final RpcMapper mapper;
  private final Path chatsDirectory;

  /**
   * Creates the settings helper.
   *
   * @param switchModelUseCase validates a model of the provider
   * @param mapper builds the command
   * @param properties tell the folder of the chats
   */
  public RpcSessionSettings(SwitchModelUseCase switchModelUseCase, RpcMapper mapper,
      HarnessProperties properties) {
    this.switchModelUseCase = switchModelUseCase;
    this.mapper = mapper;
    this.chatsDirectory = properties.chatsDirectory().toAbsolutePath().normalize();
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
    if (state.getMode() != SessionMode.CHAT && !state.isToolsSupported()) {
      state.setMode(SessionMode.CHAT);
    } else if (state.getMode() == SessionMode.CHAT) {
      state.setMode(state.defaultMode());
    }
  }

  /**
   * Puts a session that is being opened into the default mode of its folder and model.
   *
   * @param state conversation with the model applied
   */
  public void resetMode(SessionState state) {
    state.setProject(!state.getWorkingDirectory().equals(chatsDirectory));
    state.setMode(state.defaultMode());
  }

  /**
   * Changes the mode; an agent mode needs a model that can call tools, and a project with such a
   * model has no chat mode.
   *
   * @param state conversation to change
   * @param mode requested mode
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} for a mode the
   *     session cannot have
   */
  public void selectMode(SessionState state, SessionMode mode) {
    if (mode == SessionMode.CHAT && state.defaultMode() != SessionMode.CHAT) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, SessionMode.CHAT_REFUSED, null);
    }
    if (mode != SessionMode.CHAT && !state.isToolsSupported()) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS,
          "Модель " + state.getModel() + " не поддерживает инструменты; режим "
              + mode.label() + " недоступен",
          null);
    }
    state.setMode(mode);
  }
}
