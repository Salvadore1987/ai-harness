package dev.localllm.harness.adapter.claudecode.protocol;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.adapter.claudecode.dto.McpServerStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;
import dev.localllm.harness.adapter.claudecode.fixture.ClaudeCodeFixtures;

import static org.assertj.core.api.Assertions.assertThat;

class StreamJsonReaderTest {

  private final StreamJsonReader reader = new StreamJsonReader();

  @Test
  void read_MultiTurnTools_FindsTheResultsOfEveryTurn() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("multi-turn-tools");

    // Act
    List<StreamEvent> events = lines.stream().map(reader::read).toList();

    // Assert
    List<ResultEventDto> results = events.stream()
        .filter(StreamEvent.Result.class::isInstance)
        .map(event -> ((StreamEvent.Result) event).result())
        .toList();
    assertThat(results).extracting(ResultEventDto::result).containsExactly(
        "The echo tool returned: ECHO:alpha",
        "The fail tool returned the error: \"boom: disk is on fire\".",
        "Yes, 1009 is prime: it has no divisors among the primes up to 31 (its square root is "
            + "about 31.8).");
    assertThat(results).allSatisfy(result -> {
      assertThat(result.isError()).isFalse();
      assertThat(result.sessionId()).isEqualTo("c6e7bc40-1a0d-4fe6-a976-936005599f44");
    });
    assertThat(results.getFirst().modelUsage()).containsKey("claude-haiku-5-5");
    assertThat(results.getFirst().modelUsage().get("claude-haiku-5-5").contextWindow())
        .isEqualTo(1_000_000);
    assertThat(events).filteredOn(StreamEvent.SessionInit.class::isInstance).hasSize(3);
  }

  @Test
  void read_TextDeltas_JoinIntoTheAnswer() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("chat");

    // Act
    String text = lines.stream().map(reader::read)
        .filter(StreamEvent.TextDelta.class::isInstance)
        .map(event -> ((StreamEvent.TextDelta) event).text())
        .reduce("", String::concat);

    // Assert
    String result = lines.stream().map(reader::read)
        .filter(StreamEvent.Result.class::isInstance)
        .map(event -> ((StreamEvent.Result) event).result().result())
        .findFirst().orElseThrow();
    assertThat(text).isEqualTo(result);
  }

  @Test
  void read_ThinkingDeltas_CarryTheSummary() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("multi-turn-tools");

    // Act
    String thinking = lines.stream().map(reader::read)
        .filter(StreamEvent.ThinkingDelta.class::isInstance)
        .map(event -> ((StreamEvent.ThinkingDelta) event).text())
        .reduce("", String::concat);

    // Assert
    assertThat(thinking).startsWith("I'm checking whether 1009 is prime");
  }

  @Test
  void read_ApiError_IsAnErrorWithSubtypeSuccess() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("api-error-model");

    // Act
    ResultEventDto result = lines.stream().map(reader::read)
        .filter(StreamEvent.Result.class::isInstance)
        .map(event -> ((StreamEvent.Result) event).result())
        .findFirst().orElseThrow();

    // Assert
    assertThat(result.subtype()).isEqualTo("success");
    assertThat(result.isError()).isTrue();
    assertThat(result.apiErrorStatus()).isEqualTo(404);
    assertThat(result.terminalReason()).isEqualTo("api_error");
  }

  @Test
  void read_Interrupt_EndsWithAbortedResultsAndControlResponses() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("interrupt");

    // Act
    List<StreamEvent> events = lines.stream().map(reader::read).toList();

    // Assert
    assertThat(events).filteredOn(StreamEvent.Result.class::isInstance)
        .extracting(event -> ((StreamEvent.Result) event).result().terminalReason())
        .containsExactly("aborted_streaming", "aborted_tools", "completed");
    assertThat(events).filteredOn(StreamEvent.ControlResponse.class::isInstance)
        .extracting(event -> ((StreamEvent.ControlResponse) event).requestId())
        .containsExactly("req-1", "req-2");
  }

  @Test
  void read_CompactBoundary_ReportsTheTokens() {
    // Arrange
    List<String> lines = ClaudeCodeFixtures.lines("resume-compact");

    // Act
    StreamEvent.CompactBoundary boundary = lines.stream().map(reader::read)
        .filter(StreamEvent.CompactBoundary.class::isInstance)
        .map(StreamEvent.CompactBoundary.class::cast)
        .findFirst().orElseThrow();

    // Assert
    assertThat(boundary).isEqualTo(new StreamEvent.CompactBoundary(2640, 1177));
  }

  @Test
  void mcpStatus_FailedServer_ReportsTheError() {
    // Arrange
    StreamEvent.ControlResponse response = (StreamEvent.ControlResponse)
        reader.read(ClaudeCodeFixtures.lines("startup-failed").getFirst());

    // Act
    List<McpServerStatusDto> servers = reader.mcpStatus(response).mcpServers();

    // Assert
    assertThat(response.success()).isTrue();
    assertThat(servers).singleElement().satisfies(server -> {
      assertThat(server.name()).isEqualTo("harness");
      assertThat(server.status()).isEqualTo("failed");
      assertThat(server.error()).contains("HTTP 401");
    });
  }

  @Test
  void read_NotJsonOrUnknown_IsIgnored() {
    // Arrange
    // Act
    StreamEvent garbage = reader.read("not json");
    StreamEvent unknown = reader.read("{\"type\":\"rate_limit_event\"}");

    // Assert
    assertThat(garbage).isInstanceOf(StreamEvent.Ignored.class);
    assertThat(unknown).isEqualTo(new StreamEvent.Ignored("rate_limit_event"));
  }
}
