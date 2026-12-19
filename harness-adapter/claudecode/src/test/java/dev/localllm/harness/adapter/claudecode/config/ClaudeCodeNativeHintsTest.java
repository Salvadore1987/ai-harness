package dev.localllm.harness.adapter.claudecode.config;

import static org.assertj.core.api.Assertions.assertThat;

import dev.localllm.harness.adapter.claudecode.dto.McpServerStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.McpStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.ModelUsageDto;
import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;
import dev.localllm.harness.adapter.claudecode.dto.UsageDto;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

class ClaudeCodeNativeHintsTest {

  @Test
  void registerHints_StreamJsonRecords_AreReflectiveWithTheirComponents() {
    // Arrange
    RuntimeHints hints = new RuntimeHints();

    // Act
    new ClaudeCodeConfig.ClaudeCodeNativeHints().registerHints(hints,
        getClass().getClassLoader());

    // Assert
    for (Class<?> type : new Class<?>[] {ResultEventDto.class, UsageDto.class,
        ModelUsageDto.class, McpStatusDto.class, McpServerStatusDto.class}) {
      assertThat(RuntimeHintsPredicates.reflection().onType(type)
          .withMemberCategory(MemberCategory.INVOKE_DECLARED_CONSTRUCTORS)).accepts(hints);
    }
    assertThat(RuntimeHintsPredicates.reflection().onType(ClaudeCodeProperties.class))
        .accepts(hints);
  }
}
