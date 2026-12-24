package dev.localllm.harness.application.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionModeTest {

  @ParameterizedTest
  @CsvSource({
      "PLAN,         PLAN, PLAN,   PLAN,         PLAN",
      "MANUAL,       PLAN, MANUAL, MANUAL,       MANUAL",
      "ACCEPT_EDITS, PLAN, MANUAL, ACCEPT_EDITS, ACCEPT_EDITS",
      "AUTO,         PLAN, MANUAL, ACCEPT_EDITS, AUTO",
  })
  void stricter_EveryPair_PicksTheOneThatAllowsLess(PermissionMode mode, PermissionMode plan,
      PermissionMode manual, PermissionMode acceptEdits, PermissionMode auto) {
    // Act / Assert
    assertThat(mode.stricter(PermissionMode.PLAN)).isEqualTo(plan);
    assertThat(mode.stricter(PermissionMode.MANUAL)).isEqualTo(manual);
    assertThat(mode.stricter(PermissionMode.ACCEPT_EDITS)).isEqualTo(acceptEdits);
    assertThat(mode.stricter(PermissionMode.AUTO)).isEqualTo(auto);
  }

  @Test
  void stricter_NoOtherMode_KeepsItself() {
    // Act
    PermissionMode mode = PermissionMode.AUTO.stricter(null);

    // Assert
    assertThat(mode).isEqualTo(PermissionMode.AUTO);
  }
}
