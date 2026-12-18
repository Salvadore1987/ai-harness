package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.port.in.InitProjectUseCase;
import dev.localllm.harness.application.port.in.LocateProjectRulesQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcTurns;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code project.init}: writes the {@code INIT.md} rules of the current project.
 *
 * <p>A model with tool calling gets an agent turn, which runs after the response and reports
 * with the usual turn notifications. Without tool calling a template is created at once and no
 * turn starts. In a chat the call fails before any turn.
 */
@Component
public class ProjectInitMethod implements RpcMethod {

  private static final String NAME = "project.init";

  private final RpcConnection connection;
  private final RpcTurns turns;
  private final LocateProjectRulesQuery locateProjectRulesQuery;
  private final InitProjectUseCase initProjectUseCase;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param connection conversation of the client
   * @param turns prepares and starts the agent turn
   * @param locateProjectRulesQuery finds the rules file and refuses a chat
   * @param initProjectUseCase creates the template for a model without tools
   * @param mapper builds the command and the result
   */
  public ProjectInitMethod(RpcConnection connection, RpcTurns turns,
      LocateProjectRulesQuery locateProjectRulesQuery, InitProjectUseCase initProjectUseCase,
      RpcMapper mapper) {
    this.connection = connection;
    this.turns = turns;
    this.locateProjectRulesQuery = locateProjectRulesQuery;
    this.initProjectUseCase = initProjectUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public Object invoke(RpcParams params) {
    return connection.withIdleSession(NAME, state -> {
      Path file = locateProjectRulesQuery.execute(mapper.toLocateProjectRulesCriteria(state));
      if (state.isToolsSupported()) {
        return mapper.toProjectInitResult(turns.prepareInit(), file);
      }
      InitProjectResult result = initProjectUseCase.execute(mapper.toInitProjectCommand(state));
      return mapper.toProjectInitResult(result);
    });
  }

  @Override
  public void afterResponse() {
    turns.startPrepared();
  }
}
