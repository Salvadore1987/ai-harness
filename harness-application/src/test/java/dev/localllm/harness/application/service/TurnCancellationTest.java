package dev.localllm.harness.application.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TurnCancellationTest {

  private final TurnCancellation chat = new TurnCancellation();

  @Test
  void start_SingleTurnRequestedBefore_KeepsTheRequest() {
    // Arrange
    TurnCancellation turn = chat.forSingleTurn();
    turn.request();

    // Act
    turn.start();

    // Assert
    assertThat(turn.isRequested()).isTrue();
  }

  @Test
  void request_OneOfParallelTurns_LeavesTheOthersRunning() {
    // Arrange
    TurnCancellation first = chat.forSingleTurn();
    TurnCancellation second = chat.forSingleTurn();
    first.start();

    // Act
    first.request();
    second.start();

    // Assert
    assertThat(first.isRequested()).isTrue();
    assertThat(second.isRequested()).isFalse();
    assertThat(chat.isRequested()).isFalse();
  }

  @Test
  void isTurnRunning_ParallelTurns_UntilTheLastOneFinishes() {
    // Arrange
    TurnCancellation first = chat.forSingleTurn();
    TurnCancellation second = chat.forSingleTurn();
    first.start();
    second.start();

    // Act
    first.finish();
    boolean afterFirst = chat.isTurnRunning();
    second.finish();

    // Assert
    assertThat(afterFirst).isTrue();
    assertThat(chat.isTurnRunning()).isFalse();
  }
}
