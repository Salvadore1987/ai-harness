package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.StartSessionUseCase;
import dev.localllm.harness.application.port.in.SwitchProviderUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcSessionSettings;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStartParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code session.start}: starts a new session in a project directory.
 *
 * <p>Provider and model default to those of the current conversation, the mode to {@code manual}
 * in a project and {@code chat} elsewhere or without tools. A new provider is
 * checked for availability and brings its default model unless a model is given; the model is
 * validated. If any step fails, the current conversation stays as it was.
 */
@Component
public class SessionStartMethod implements RpcMethod {

  private final StartSessionUseCase startSessionUseCase;
  private final SwitchProviderUseCase switchProviderUseCase;
  private final RpcSessionSettings settings;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param startSessionUseCase issues the session id
   * @param switchProviderUseCase checks a new provider
   * @param settings validates the model and the mode
   * @param connection conversation of the client
   * @param mapper converts params and results
   */
  public SessionStartMethod(
      StartSessionUseCase startSessionUseCase,
      SwitchProviderUseCase switchProviderUseCase,
      RpcSessionSettings settings,
      RpcConnection connection,
      RpcMapper mapper) {
    this.startSessionUseCase = startSessionUseCase;
    this.switchProviderUseCase = switchProviderUseCase;
    this.settings = settings;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.start";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionStartParams request = params.read(SessionStartParams.class);
    Path cwd = RpcParams.directory(request.cwd());
    return connection.withIdleState(name(), current -> {
      SessionState next = current.copyIn(cwd);
      String provider = request.provider();
      if (provider != null && !provider.isBlank()) {
        ProviderId requested = mapper.toProvider(provider);
        if (!requested.equals(next.getProvider())) {
          next.applyProvider(
              switchProviderUseCase.execute(mapper.toSwitchProviderCommand(requested)));
        }
      }
      String model = request.model();
      settings.selectModel(next, model == null || model.isBlank() ? next.getModel() : model);
      settings.resetMode(next);
      String mode = request.mode();
      if (mode != null && !mode.isBlank()) {
        settings.selectMode(next, mapper.toMode(mode));
      }
      next.startNew(startSessionUseCase.execute(mapper.toStartSessionCommand(next)).sessionId());
      applySwitches(next, request);
      connection.replaceState(next);
      return mapper.toSessionStateDto(next);
    });
  }

  private static void applySwitches(SessionState next, SessionStartParams request) {
    Boolean memory = request.memory();
    if (memory != null) {
      next.setMemoryDefault(memory);
    }
    Boolean knowledge = request.knowledge();
    if (knowledge != null) {
      next.setKnowledgeDefault(knowledge);
    }
    Boolean agentAutostart = request.agentAutostart();
    if (agentAutostart != null) {
      next.setAgentAutostartDefault(agentAutostart);
    }
  }
}
