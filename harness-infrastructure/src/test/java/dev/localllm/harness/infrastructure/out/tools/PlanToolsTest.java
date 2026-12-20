package dev.localllm.harness.infrastructure.out.tools;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PlanToolsTest {

  private final PlanTools tools = new PlanTools();

  @Test
  void presentPlan_ApprovedPlan_TellsToCarryItOut() {
    // Act
    String result = tools.presentPlan("1. Создать файл");

    // Assert
    assertThat(result).contains("Carry out the plan now");
  }

  @Test
  void presentPlan_BlankPlan_IsRefused() {
    // Act & Assert
    assertThatIllegalArgumentException().isThrownBy(() -> tools.presentPlan("  "));
  }
}
