package dev.localllm.harness.adapter.openai.toolcall;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;

import static org.assertj.core.api.Assertions.assertThat;

class ToolCallCollectorTest {

  private static final ToolSpec READ_FILE = new ToolSpec("read_file", "Reads a file",
      "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"}},"
          + "\"required\":[\"path\"]}",
      ToolSource.BUILTIN, null);

  @Test
  void finish_WithNameRepeatedInEveryFragment_KeepsItOnce() {
    // Arrange
    ToolCallCollector collector = collector();
    collector.append(0, "call_1", "read_file", "{\"path\":");
    collector.append(0, null, "read_file", "\"A.java\"}");

    // Act
    CollectedToolCalls collected = collector.finish();

    // Assert
    assertThat(collected.calls())
        .containsExactly(new ToolCall("call_1", "read_file", "{\"path\":\"A.java\"}"));
  }

  @Test
  void finish_WithoutIdAndArguments_GeneratesTheIdAndSendsAnEmptyObject() {
    // Arrange
    ToolCallCollector collector = collector();
    collector.append(0, null, "list_files", null);

    // Act
    CollectedToolCalls collected = collector.finish();

    // Assert
    assertThat(collected.error()).isNull();
    assertThat(collected.calls()).singleElement().satisfies(call -> {
      assertThat(call.id()).isNotBlank();
      assertThat(call.name()).isEqualTo("list_files");
      assertThat(call.argumentsJson()).isEqualTo("{}");
    });
  }

  @Test
  void finish_WithCallWithoutName_ReturnsTheError() {
    // Arrange
    ToolCallCollector collector = collector();
    collector.append(0, "call_1", "read_file", "{\"path\":\"A.java\"}");
    collector.append(1, "call_2", null, "{}");

    // Act
    CollectedToolCalls collected = collector.finish();

    // Assert
    assertThat(collected.calls()).isEmpty();
    assertThat(collected.error()).isEqualTo("a tool call has no tool name");
  }

  @Test
  void finish_WithArgumentsThatAreNotAnObject_ReturnsTheError() {
    // Arrange
    ToolCallCollector collector = collector();
    collector.append(0, "call_1", "read_file", "[1]");

    // Act
    CollectedToolCalls collected = collector.finish();

    // Assert
    assertThat(collected.calls()).isEmpty();
    assertThat(collected.error()).contains("not a JSON object");
  }

  @Test
  void hasCalls_BeforeAndAfterTheFirstFragment_TellsWhetherACallArrived() {
    // Arrange
    ToolCallCollector collector = collector();
    boolean before = collector.hasCalls();

    // Act
    collector.append(0, "call_1", null, null);

    // Assert
    assertThat(before).isFalse();
    assertThat(collector.hasCalls()).isTrue();
  }

  private static ToolCallCollector collector() {
    return new ToolCallCollector(List.of(READ_FILE), new ToolArgumentsValidator());
  }
}
