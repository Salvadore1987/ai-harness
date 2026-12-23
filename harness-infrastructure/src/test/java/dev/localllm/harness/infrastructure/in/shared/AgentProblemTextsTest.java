package dev.localllm.harness.infrastructure.in.shared;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.AgentProblem.Kind;

import static org.assertj.core.api.Assertions.assertThat;

class AgentProblemTextsTest {

  @Test
  void describe_EveryKind_HasItsOwnTextWithTheDetail() {
    // Act
    List<String> texts = Arrays.stream(Kind.values())
        .map(kind -> AgentProblemTexts.describe(new AgentProblem(kind, "x"))).toList();

    // Assert
    assertThat(texts).doesNotHaveDuplicates().allMatch(text -> text.endsWith(" (x)"));
    assertThat(AgentProblemTexts.describe(new AgentProblem(Kind.UNKNOWN_SKILL, null)))
        .isEqualTo("нет такого скилла");
  }
}
