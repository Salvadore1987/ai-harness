package dev.localllm.harness.application.model;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentTreeTest {

  private final WriteRight right = new WriteRight();
  private final WriteRight.Writer lead = new WriteRight.Writer("lead", null);
  private final WriteRight.Writer called = new WriteRight.Writer("called", lead);
  private final WriteRight.Writer other = new WriteRight.Writer("other", null);

  @Test
  void request_CalledAgentWaitsBeforeItsCallerGetsTheRight_GetsItWithTheCaller() {
    // Arrange
    WriteRight.Request first = right.request(other);
    WriteRight.Request caller = right.request(lead);
    WriteRight.Request below = right.request(called);

    // Act
    right.giveBack(first);

    // Assert
    assertThat(caller.granted()).isCompletedWithValueMatching(names -> names.contains("other"));
    assertThat(below.granted()).isCompleted();
  }

  @Test
  void request_CalledAgentHasTheRight_KeepsEveryoneElseWaiting() {
    // Arrange
    WriteRight.Request below = right.request(called);
    WriteRight.Request second = right.request(new WriteRight.Writer("second", lead));
    WriteRight.Request outside = right.request(other);

    // Act
    right.giveBack(below);

    // Assert
    assertThat(second.granted()).isCompleted();
    assertThat(outside.granted()).isNotDone();
    assertThat(right.holder(outside)).contains("second");
  }

  @Test
  void request_Withdrawn_LetsTheNextOneHaveTheRight() {
    // Arrange
    WriteRight.Request first = right.request(lead);
    WriteRight.Request withdrawn = right.request(other);
    WriteRight.Request last = right.request(new WriteRight.Writer("last", null));
    withdrawn.granted().cancel(false);

    // Act
    right.giveBack(first);
    right.giveBack(withdrawn);

    // Assert
    assertThat(last.granted()).isCompletedWithValueMatching(
        names -> names.equals(List.of("lead")));
  }

  @Test
  void seat_TwoCallsWait_IsTakenAgainWithTheLastOne() {
    // Arrange
    AgentTree tree = new AgentTree(1);
    AgentSeat seat = new AgentSeat(tree);
    AgentSeat waiting = new AgentSeat(tree);
    assertThat(seat.take()).isCompleted();
    CompletableFuture<Void> next = waiting.take();
    seat.leave();
    seat.leave();

    // Act
    CompletableFuture<Void> firstBack = seat.take();
    CompletableFuture<Void> secondBack = seat.take();

    // Assert
    assertThat(next).isCompleted();
    assertThat(firstBack).isCompleted();
    assertThat(secondBack).isNotDone();
    waiting.close();
    assertThat(secondBack).isCompleted();
  }

  @Test
  void seat_ClosedWhileTheAgentWaits_IsNotTakenAgain() {
    // Arrange
    AgentTree tree = new AgentTree(1);
    AgentSeat seat = new AgentSeat(tree);
    assertThat(seat.take()).isCompleted();
    seat.leave();

    // Act
    seat.close();
    CompletableFuture<Void> late = seat.take();

    // Assert
    assertThat(late).isDone();
    assertThat(new AgentSeat(tree).take()).isCompleted();
  }
}
