package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ValidateAgentQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentProblemsResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentValidateParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.validate}: the problems of an agent, also of a draft that is not saved.
 */
@Component
public class AgentValidateMethod implements RpcMethod {

  private final ValidateAgentQuery validateAgentQuery;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param validateAgentQuery checks the agent
   * @param mapper converts params and results
   */
  public AgentValidateMethod(ValidateAgentQuery validateAgentQuery, RpcAgentMapper mapper) {
    this.validateAgentQuery = validateAgentQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.validate";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentValidateParams request = params.read(AgentValidateParams.class);
    return new AgentProblemsResult(mapper.toProblemDtos(validateAgentQuery.execute(
        mapper.toValidateCriteria(
            mapper.toDefinition(RpcParams.required(request.definition(), "definition")),
            RpcParams.directory(request.cwd())))));
  }
}
