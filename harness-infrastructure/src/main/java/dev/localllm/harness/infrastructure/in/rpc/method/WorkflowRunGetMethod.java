package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetWorkflowRunQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcWorkflowMapper;

/**
 * {@code workflow.run.get}: the snapshot of a run with its stored feed.
 */
@Component
public class WorkflowRunGetMethod implements RpcMethod {

  private final GetWorkflowRunQuery getRunQuery;
  private final RpcWorkflowMapper mapper;

  /**
   * Creates the method.
   *
   * @param getRunQuery reads the run
   * @param mapper converts params and results
   */
  public WorkflowRunGetMethod(GetWorkflowRunQuery getRunQuery, RpcWorkflowMapper mapper) {
    this.getRunQuery = getRunQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "workflow.run.get";
  }

  @Override
  public Object invoke(RpcParams params) {
    return mapper.toRunGetResult(getRunQuery.execute(mapper.toGetRunCriteria(
        mapper.toRunId(params.read(WorkflowRunIdParams.class).runId()))));
  }
}
