package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

import static org.assertj.core.api.Assertions.assertThat;

class SessionStatusTest {

  private final SessionState session = new CliTestContext().session();
  private final SessionStatus status = new SessionStatus(
      criteria -> new ContextUsageResult(10, 100, 10, List.of(), List.of(), null),
      Mappers.getMapper(ReplCliMapper.class));

  @Test
  void line_AfterRefresh_ShowsTheShareOnlyForTheMeasuredSessionAndModel()
      throws InterruptedException {
    // Arrange
    CountDownLatch measured = new CountDownLatch(1);
    status.refresh(session, measured::countDown);
    assertThat(measured.await(5, TimeUnit.SECONDS)).isTrue();

    // Act
    Integer share = status.line(session).contextPercent();
    session.applyModelName("other");
    Integer ofAnotherModel = status.line(session).contextPercent();
    session.applyModelName("qwen3.5:27b");
    session.startNew(SessionId.newId());
    Integer ofAnotherSession = status.line(session).contextPercent();

    // Assert
    assertThat(share).isEqualTo(10);
    assertThat(ofAnotherModel).isNull();
    assertThat(ofAnotherSession).isNull();
  }
}
