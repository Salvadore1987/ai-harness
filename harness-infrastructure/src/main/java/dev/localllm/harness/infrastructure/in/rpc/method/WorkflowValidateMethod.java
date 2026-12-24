package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ValidateWorkflowQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowProblemsResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowValidateParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.validate}: the problems of a workflow, also of a draft that is not saved.
 */
@Component
public class WorkflowValidateMethod implements RpcMethod {

  private final ValidateWorkflowQuery validateWorkflowQuery;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param validateWorkflowQuery checks the workflow
   * @param mapper converts params and results
   */
  public WorkflowValidateMethod(
      ValidateWorkflowQuery validateWorkflowQuery,
      RpcWorkflowMapper mapper) {
    this.validateWorkflowQuery = validateWorkflowQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.validate";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowValidateParams request = params.read(WorkflowValidateParams.class);
    return new WorkflowProblemsResult(mapper.toProblemDtos(validateWorkflowQuery.execute(
        mapper.toValidateCriteria(mapper.toDefinition(
            RpcParams.required(request.definition(), "definition")),
            request.cwd() == null ? null : RpcParams.directory(request.cwd())))));
  }
}
