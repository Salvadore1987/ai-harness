package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;
import dev.localllm.harness.application.port.in.ToggleKnowledgeUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;

/**
 * {@code knowledge.toggle}: switches the knowledge base of the current session; the collections
 * stay. A resumed session keeps the switch.
 */
@Component
public class KnowledgeToggleMethod implements RpcMethod {

  private final ToggleKnowledgeUseCase toggleKnowledgeUseCase;
  private final RpcConnection connection;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param toggleKnowledgeUseCase stores the switch
   * @param connection current session
   * @param mapper converts params and results
   */
  public KnowledgeToggleMethod(ToggleKnowledgeUseCase toggleKnowledgeUseCase,
      RpcConnection connection,
      RpcKnowledgeMapper mapper) {
    this.toggleKnowledgeUseCase = toggleKnowledgeUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.toggle";
  }

  @Override
  public Object invoke(RpcParams params) {
    boolean enabled =
        RpcParams.required(params.read(KnowledgeToggleParams.class).enabled(), "enabled");
    return connection.withIdleSession(name(), current -> {
      KnowledgeToggleResult result =
          toggleKnowledgeUseCase.execute(mapper.toToggleCommand(current, enabled));
      current.setKnowledgeEnabled(result.enabled());
      return mapper.toToggleDto(result);
    });
  }
}
