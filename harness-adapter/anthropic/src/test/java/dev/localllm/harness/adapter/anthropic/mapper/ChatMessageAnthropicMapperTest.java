package dev.localllm.harness.adapter.anthropic.mapper;

import java.util.List;

import com.anthropic.models.messages.ContentBlockParam;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.anthropic.dto.StoredBlock;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.Role;

import static org.assertj.core.api.Assertions.assertThat;

class ChatMessageAnthropicMapperTest {

  private final ChatMessageAnthropicMapper mapper =
      Mappers.getMapper(ChatMessageAnthropicMapper.class);

  @Test
  void toSystemPrompt_WithSystemMessages_JoinsThemAndSkipsOthers() {
    // Arrange
    List<ChatMessage> history = List.of(new ChatMessage(Role.SYSTEM, "You are a harness"),
        new ChatMessage(Role.USER, "hi"), new ChatMessage(Role.SYSTEM, "Summary"));

    // Act
    String system = mapper.toSystemPrompt(history);

    // Assert
    assertThat(system).isEqualTo("You are a harness\n\nSummary");
  }

  @Test
  void toContentBlocks_WithStoredAnswerWithoutThinking_KeepsTextAndToolUseInOrder() {
    // Arrange
    List<StoredBlock> stored = List.of(
        new StoredBlock(StoredBlock.THINKING, "", "c2ln", null, null, null, null),
        new StoredBlock(StoredBlock.TEXT, "Reading", null, null, null, null, null),
        new StoredBlock(StoredBlock.REDACTED_THINKING, null, null, "ZGF0YQ", null, null, null),
        new StoredBlock(StoredBlock.TOOL_USE, null, null, null, "toolu_1", "read_file",
            "{\"path\":\"A.java\"}"));

    // Act
    List<ContentBlockParam> withThinking = mapper.toContentBlocks(stored, true);
    List<ContentBlockParam> withoutThinking = mapper.toContentBlocks(stored, false);

    // Assert
    assertThat(withThinking).hasSize(4);
    assertThat(withThinking.get(0).asThinking().signature()).isEqualTo("c2ln");
    assertThat(withThinking.get(0).asThinking().thinking()).isEmpty();
    assertThat(withThinking.get(2).asRedactedThinking().data()).isEqualTo("ZGF0YQ");
    assertThat(withoutThinking).hasSize(2);
    assertThat(withoutThinking.get(0).asText().text()).isEqualTo("Reading");
    assertThat(withoutThinking.get(1).asToolUse().input()._additionalProperties().get("path"))
        .hasToString("A.java");
  }
}
