package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcApprovalAdapter;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRespondParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code approval.respond}: answers the question of {@code approval.requested}. A question that
 * is no longer open, for example after a cancelled turn, is reported as not accepted.
 */
@Component
public class ApprovalRespondMethod implements RpcMethod {

  private final RpcApprovalAdapter approvals;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param approvals the open question
   * @param mapper converts params and results
   */
  public ApprovalRespondMethod(RpcApprovalAdapter approvals, RpcMapper mapper) {
    this.approvals = approvals;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "approval.respond";
  }

  @Override
  public Object invoke(RpcParams params) {
    ApprovalRespondParams request = params.read(ApprovalRespondParams.class);
    String approvalId = RpcParams.required(request.approvalId(), "approvalId");
    String answer = RpcParams.required(request.answer(), "answer");
    return mapper.toApprovalRespondResult(approvals.respond(
        approvalId.strip(), mapper.toApprovalDecision(answer, request.comment())));
  }
}
