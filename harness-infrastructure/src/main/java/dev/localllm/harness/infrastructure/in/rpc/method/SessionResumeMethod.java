package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.port.in.ResumeSessionUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcSessionSettings;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionResumeParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code session.resume}: continues a stored session with its provider and model; thinking carries
 * over from the current conversation, the mode starts again from the default one.
 */
@Component
public class SessionResumeMethod implements RpcMethod {

  private final ResumeSessionUseCase resumeSessionUseCase;
  private final RpcSessionSettings settings;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param resumeSessionUseCase finds the session and checks its provider
   * @param settings validates the model of the session
   * @param connection conversation of the client
   * @param mapper converts params and results
   */
  public SessionResumeMethod(
      ResumeSessionUseCase resumeSessionUseCase,
      RpcSessionSettings settings,
      RpcConnection connection,
      RpcMapper mapper) {
    this.resumeSessionUseCase = resumeSessionUseCase;
    this.settings = settings;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "session.resume";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionResumeParams request = params.read(SessionResumeParams.class);
    Path cwd = RpcParams.directory(request.cwd());
    String reference = request.reference() == null ? "" : request.reference();
    return connection.withIdleState(name(), current -> {
      SessionSummaryResult resumed =
          resumeSessionUseCase.execute(mapper.toResumeSessionCommand(cwd, reference));
      SessionState next = current.copyIn(cwd);
      next.resume(resumed);
      settings.selectModel(next, resumed.model());
      settings.resetMode(next);
      connection.replaceState(next);
      return mapper.toSessionStateDto(next);
    });
  }
}
