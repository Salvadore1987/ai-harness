package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SystemPrompt;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderTest {

  private static final Path CWD = Path.of("/work/project");
  private static final Path GLOBAL = Path.of("/harness/INIT.md");
  private static final ChatMessage QUESTION = new ChatMessage(Role.USER, "Вопрос");
  private static final ChatMessage SUMMARY = new ChatMessage(Role.SYSTEM, "Сводка");

  private final FakeInstructionsPort instructions = new FakeInstructionsPort();

  @Test
  void build_AgentWithoutRules_HasOnlyBaseWithWorkingDirectory() {
    // Act
    SystemPrompt prompt = builder(8000).build(PromptMode.AGENT, CWD);

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.BASE);
    assertThat(prompt.text()).startsWith("You are a coding assistant")
        .endsWith("Working directory: " + CWD);
    assertThat(prompt.instructions()).isEmpty();
  }

  @Test
  void build_GlobalAndProjectRules_PutsGlobalFirstUnderOneHeader() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.").withProject(CWD, "  Тесты: ./gradlew test\n");

    // Act
    SystemPrompt prompt = builder(8000).build(PromptMode.AGENT, CWD);

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.BASE, PromptSectionKind.INSTRUCTIONS);
    assertThat(prompt.sections().get(1).text()).isEqualTo("""
        # Rules from INIT.md
        The user wrote these rules for this work. Follow them.

        ## Global rules (/harness/INIT.md)
        Отвечай кратко.

        ## Project rules (/work/project/INIT.md)
        Тесты: ./gradlew test""");
    assertThat(prompt.instructions()).containsExactly(
        new InstructionFile(InstructionScope.GLOBAL, GLOBAL, 15, false),
        new InstructionFile(InstructionScope.PROJECT, CWD.resolve("INIT.md"), 21, false));
  }

  @Test
  void build_RulesOverLimit_CutsLaterFileAndSaysHowMuchIsMissing() {
    // Arrange
    instructions.withGlobal("g".repeat(6)).withProject(CWD, "p".repeat(10));

    // Act
    SystemPrompt prompt = builder(10).build(PromptMode.CHAT, CWD);

    // Assert
    assertThat(prompt.text()).contains("g".repeat(6) + "\n\n## Project rules")
        .contains("\n" + "p".repeat(4) + "\n[Truncated: 6 more characters")
        .doesNotContain("p".repeat(5));
    assertThat(prompt.instructions()).extracting(InstructionFile::truncated)
        .containsExactly(false, true);
  }

  @Test
  void requestMessages_ChatWithoutRules_IsHistoryUnchanged() {
    // Arrange
    List<ChatMessage> history = List.of(SUMMARY, QUESTION);

    // Act
    List<ChatMessage> messages = builder(8000).requestMessages(PromptMode.CHAT, CWD, history);

    // Assert
    assertThat(messages).containsExactly(SUMMARY, QUESTION);
  }

  @Test
  void requestMessages_ChatWithRules_PutsRulesBeforeHistory() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.");

    // Act
    List<ChatMessage> messages =
        builder(8000).requestMessages(PromptMode.CHAT, CWD, List.of(QUESTION));

    // Assert
    assertThat(messages).hasSize(2);
    assertThat(messages.getFirst().role()).isEqualTo(Role.SYSTEM);
    assertThat(messages.getFirst().content()).startsWith("# Rules from INIT.md")
        .endsWith("Отвечай кратко.");
    assertThat(messages.get(1)).isEqualTo(QUESTION);
  }

  @Test
  void requestMessages_WithCompactionSummary_MergesItAfterThePrompt() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.");

    // Act
    List<ChatMessage> messages =
        builder(8000).requestMessages(PromptMode.CHAT, CWD, List.of(SUMMARY, QUESTION));

    // Assert
    assertThat(messages).hasSize(2);
    assertThat(messages.getFirst().content())
        .endsWith("Отвечай кратко.\n\nSummary of the earlier conversation:\nСводка");
  }

  @Test
  void requestMessages_EveryCall_ReadsRulesAgain() {
    // Arrange
    SystemPromptBuilder builder = builder(8000);
    builder.requestMessages(PromptMode.CHAT, CWD, List.of(QUESTION));

    // Act
    builder.requestMessages(PromptMode.CHAT, CWD, List.of(QUESTION));

    // Assert
    assertThat(instructions.requested()).containsExactly(CWD, CWD);
  }

  private SystemPromptBuilder builder(int maxChars) {
    return new SystemPromptBuilder(instructions, new PromptPolicy(maxChars));
  }
}
