package dev.localllm.harness.application.service;

import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PromptTemplateTest {

  @Test
  void names_RepeatedAndSpacedNames_ReturnsEachOnce() {
    // Arrange
    PromptTemplate template = new PromptTemplate("{{input}} {{ plan }} {{plan}} {single} {{}}");

    // Act & Assert
    assertThat(template.names()).containsExactly("", "input", "plan");
  }

  @Test
  void render_ValueWithBracesAndDollar_IsNotExpandedAgain() {
    // Arrange
    PromptTemplate template = new PromptTemplate("Task: {{input}}\nPlan: {{plan}}");

    // Act
    String prompt = template.render(Map.of("input", "use {{plan}} and $1 \\n", "plan", "P"));

    // Assert
    assertThat(prompt).isEqualTo("Task: use {{plan}} and $1 \\n\nPlan: P");
  }

  @Test
  void render_NameWithoutValue_BecomesEmpty() {
    // Arrange
    PromptTemplate template = new PromptTemplate("[{{review}}]");

    // Act & Assert
    assertThat(template.render(Map.of())).isEqualTo("[]");
  }
}
