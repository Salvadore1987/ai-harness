package dev.localllm.harness.adapter.anthropic.thinking;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.Tool;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.anthropic.dto.StoredBlock;
import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ToolSpecAnthropicMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;

import static org.assertj.core.api.Assertions.assertThat;

class HistoryAssemblerTest {

  private static final String SYSTEM = "You are a coding assistant";
  private static final ToolCall READ = new ToolCall("toolu_1", "read_file", "{\"path\":\"A\"}");
  private static final ToolCall LIST = new ToolCall("toolu_2", "glob", "{}");

  private final StoredTurnCodec codec = new StoredTurnCodec();
  private final HistoryAssembler assembler =
      new HistoryAssembler(Mappers.getMapper(ChatMessageAnthropicMapper.class), codec);
  private final List<Tool> tools = Mappers.getMapper(ToolSpecAnthropicMapper.class).toTools(
      List.of(new ToolSpec("read_file", "Reads a file", "{\"type\":\"object\"}",
          ToolSource.BUILTIN, null)));

  @Test
  void assemble_WithParallelToolResults_SendsThemInOneUserMessage() {
    // Arrange
    ToolCall first = new ToolCall("toolu_1", "read_file", "{\"path\":\"A.java\"}");
    ToolCall second = new ToolCall("toolu_2", "glob", "{}");
    List<ChatMessage> history = List.of(
        new ChatMessage(Role.SYSTEM, "system"),
        new ChatMessage(Role.USER, "look"),
        ChatMessage.assistant("Reading", List.of(first, second)),
        ChatMessage.toolResult(result(first, "class A")),
        ChatMessage.toolResult(result(second, "A.java")),
        new ChatMessage(Role.ASSISTANT, "Done"));

    // Act
    List<MessageParam> params = assemble(history);

    // Assert
    assertThat(params).hasSize(4);
    assertThat(params.get(0).isUser()).isTrue();
    List<ContentBlockParam> assistant = blocks(params.get(1));
    assertThat(assistant).hasSize(3);
    assertThat(assistant.get(0).asText().text()).isEqualTo("Reading");
    assertThat(assistant.get(1).asToolUse().id()).isEqualTo("toolu_1");
    assertThat(assistant.get(1).asToolUse().name()).isEqualTo("read_file");
    assertThat(assistant.get(1).asToolUse().input()._additionalProperties().get("path"))
        .hasToString("A.java");
    List<ContentBlockParam> results = blocks(params.get(2));
    assertThat(results).extracting(block -> block.asToolResult().toolUseId())
        .containsExactly("toolu_1", "toolu_2");
    assertThat(params.get(3).isAssistant()).isTrue();
  }

  @Test
  void assemble_WithUnreadableToolCall_SendsItsErrorAsText() {
    // Arrange
    ToolCall unreadable = ToolCall.parseError();
    List<ChatMessage> history = List.of(
        new ChatMessage(Role.USER, "look"),
        ChatMessage.assistant("", List.of(unreadable)),
        ChatMessage.toolResult(result(unreadable, "TOOL_ERROR: bad input")));

    // Act
    List<MessageParam> params = assemble(history);

    // Assert
    assertThat(params).hasSize(1);
    assertThat(blocks(params.get(0))).extracting(block -> block.asText().text())
        .containsExactly("look", "TOOL_ERROR: bad input");
  }

  @Test
  void assemble_WithBlankAssistantMessage_LeavesItOutAndMergesNeighbours() {
    // Arrange
    List<ChatMessage> history = List.of(
        new ChatMessage(Role.USER, "first"),
        new ChatMessage(Role.ASSISTANT, "  "),
        new ChatMessage(Role.USER, "second"));

    // Act
    List<MessageParam> params = assemble(history);

    // Assert
    assertThat(params).hasSize(1);
    assertThat(blocks(params.get(0))).hasSize(2);
  }

  @Test
  void assemble_InAToolLoopWithUnchangedPrefix_SendsTheThinkingBack() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER, "look")));
    answer(history, SYSTEM, tools, "sig-1", READ);

    // Act
    List<MessageParam> params = assembler.assemble(SYSTEM, tools, history).messages();

    // Assert
    List<ContentBlockParam> assistant = blocks(params.get(1));
    assertThat(assistant).hasSize(2);
    assertThat(assistant.get(0).asThinking().signature()).isEqualTo("sig-1");
    assertThat(assistant.get(1).asToolUse().id()).isEqualTo("toolu_1");
  }

  @Test
  void assemble_AfterTheSystemPromptChanged_LeavesTheThinkingOutButKeepsTheCall() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER, "look")));
    answer(history, SYSTEM, tools, "sig-1", READ);

    // Act
    List<MessageParam> params =
        assembler.assemble(SYSTEM + "\n\nSummary: earlier work", tools, history).messages();

    // Assert
    List<ContentBlockParam> assistant = blocks(params.get(1));
    assertThat(assistant).hasSize(1);
    assertThat(assistant.get(0).asToolUse().id()).isEqualTo("toolu_1");
  }

  @Test
  void assemble_AfterTheToolsChanged_LeavesTheThinkingOut() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER, "look")));
    answer(history, SYSTEM, tools, "sig-1", READ);

    // Act
    List<MessageParam> params = assembler.assemble(SYSTEM, List.of(), history).messages();

    // Assert
    assertThat(blocks(params.get(1))).noneMatch(ContentBlockParam::isThinking);
  }

  @Test
  void assemble_WithOldInvalidAndNewValidThinking_SendsOnlyTheNewThinking() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER, "look")));
    answer(history, SYSTEM, tools, "sig-old", READ);
    String changedSystem = SYSTEM + "\n\nSummary";
    answer(history, changedSystem, tools, "sig-new", LIST);

    // Act
    List<MessageParam> params = assembler.assemble(changedSystem, tools, history).messages();

    // Assert
    assertThat(blocks(params.get(1))).noneMatch(ContentBlockParam::isThinking);
    assertThat(blocks(params.get(3)).get(0).asThinking().signature()).isEqualTo("sig-new");
  }

  @Test
  void assemble_WithStateOfAnotherProvider_SendsTheTextAsStored() {
    // Arrange
    List<ChatMessage> history = List.of(new ChatMessage(Role.USER, "hi"),
        ChatMessage.assistant("Hello", List.of(), new ProviderState(LlmProvider.OLLAMA, "{}")));

    // Act
    List<MessageParam> params = assembler.assemble(SYSTEM, tools, history).messages();

    // Assert
    assertThat(blocks(params.get(1))).extracting(block -> block.asText().text())
        .containsExactly("Hello");
  }

  @Test
  void assemble_SameHistoryTwice_GivesTheSamePrefix() {
    // Arrange
    List<ChatMessage> history = new ArrayList<>(List.of(new ChatMessage(Role.USER, "look")));
    answer(history, SYSTEM, tools, "sig-1", READ);

    // Act
    String first = assembler.assemble(SYSTEM, tools, history).prefix();
    String second = assembler.assemble(SYSTEM, tools, List.copyOf(history)).prefix();

    // Assert
    assertThat(first).isEqualTo(second).hasSize(64);
  }

  /**
   * Appends an answer with thinking and a tool call, produced after the current history with the
   * given system prompt and tools, and the result of the call.
   */
  private void answer(List<ChatMessage> history, String system, List<Tool> requestTools,
      String signature, ToolCall call) {
    String prefix = assembler.assemble(system, requestTools, history).prefix();
    ProviderState state = codec.encode(new StoredTurn(StoredTurnCodec.VERSION, prefix, List.of(
        new StoredBlock(StoredBlock.THINKING, "", signature, null, null, null, null),
        new StoredBlock(StoredBlock.TOOL_USE, null, null, null, call.id(), call.name(),
            call.argumentsJson()))));
    history.add(ChatMessage.assistant("", List.of(call), state));
    history.add(ChatMessage.toolResult(result(call, "ok")));
  }

  private List<MessageParam> assemble(List<ChatMessage> history) {
    return assembler.assemble("system", List.of(), history).messages();
  }

  private static ToolResult result(ToolCall call, String output) {
    return new ToolResult(call.id(), call.name(), output, false, false, Duration.ZERO);
  }

  private static List<ContentBlockParam> blocks(MessageParam param) {
    return param.isUser()
        ? param.asUser().content().asContentBlockParams()
        : param.asAssistant().content().asContentBlockParams();
  }
}
