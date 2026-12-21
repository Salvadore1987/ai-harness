package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.SaveWorkflowUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.save}: writes a workflow, also one with problems; refused if its file changed
 * since the editor opened it.
 */
@Component
public class WorkflowSaveMethod implements RpcMethod {

  private final SaveWorkflowUseCase saveWorkflowUseCase;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param saveWorkflowUseCase writes the file
   * @param mapper converts params and results
   */
  public WorkflowSaveMethod(SaveWorkflowUseCase saveWorkflowUseCase, RpcWorkflowMapper mapper) {
    this.saveWorkflowUseCase = saveWorkflowUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.save";
  }

  @Override
  public Object invoke(RpcParams params) {
    WorkflowSaveParams request = params.read(WorkflowSaveParams.class);
    return mapper.toSavedResult(saveWorkflowUseCase.execute(mapper.toSaveCommand(
        mapper.toDefinition(RpcParams.required(request.definition(), "definition")),
        mapper.toScope(request.scope()), RpcParams.directory(request.cwd()),
        request.revision())));
  }
}
