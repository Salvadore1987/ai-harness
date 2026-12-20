package dev.localllm.harness.infrastructure.out.routing;

import java.util.concurrent.CompletableFuture;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.port.out.ApprovalPort;

/**
 * The {@link ApprovalPort} the services get: asks the user where the process talks to them. The
 * terminal by default; {@code harness serve} routes the questions to the desktop client.
 */
@Primary
@Component
public class RoutingApprovalAdapter implements ApprovalPort {

  private volatile ApprovalPort target;

  /**
   * Creates the router.
   *
   * @param terminal asks the user until another target is routed
   */
  public RoutingApprovalAdapter(@Qualifier("cliApprovalAdapter") ApprovalPort terminal) {
    this.target = terminal;
  }

  /**
   * Sends the following questions elsewhere.
   *
   * @param user the new target
   */
  public void route(ApprovalPort user) {
    this.target = user;
  }

  @Override
  public CompletableFuture<ApprovalDecision> request(ApprovalRequest request) {
    return target.request(request);
  }
}
