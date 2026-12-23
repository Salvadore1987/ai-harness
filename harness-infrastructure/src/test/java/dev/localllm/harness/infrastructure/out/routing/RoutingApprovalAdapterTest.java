package dev.localllm.harness.infrastructure.out.routing;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingApprovalAdapterTest {

  @Test
  void request_AfterRoute_AsksTheNewTargetOnly() {
    // Arrange
    FakeApprovalPort terminal = new FakeApprovalPort();
    FakeApprovalPort desktop = new FakeApprovalPort();
    RoutingApprovalAdapter router = new RoutingApprovalAdapter(terminal);
    ApprovalRequest request = new ApprovalRequest(SessionId.newId(), Path.of("project"),
        new ToolCall("call-1", "run_command", "{}"), ApprovalReason.MODE, null, null);

    // Act
    router.request(request);
    router.route(desktop);
    router.request(request);

    // Assert
    assertThat(terminal.requests()).hasSize(1);
    assertThat(desktop.requests()).hasSize(1);
  }
}
