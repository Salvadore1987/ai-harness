package dev.localllm.harness.infrastructure.out.routing;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;

import static org.assertj.core.api.Assertions.assertThat;

class RoutingTurnOutputAdapterTest {

  private final TestTerminals.Captured terminal = TestTerminals.dumb();
  private final RoutingTurnOutputAdapter router = new RoutingTurnOutputAdapter(
      new ConsoleTurnOutputAdapter(terminal.terminal(),
          TestProperties.create(Path.of("build/harness-home"), false), new DisplayOptions()));

  @Test
  void onContent_ByDefault_PrintsToTerminal() {
    // Act
    router.onContent("Привет");

    // Assert
    assertThat(terminal.plainText()).isEqualTo("Привет");
  }

  @Test
  void onContent_AfterRoute_GoesToNewPresentationOnly() {
    // Arrange
    RecordingTurnOutputPort desktop = new RecordingTurnOutputPort();
    router.route(desktop);

    // Act
    router.onThinking("хм");
    router.onContent("Привет");
    router.subAgent(new SubAgentCall("a1", null, "reviewer")).orElseThrow().onContent("агент");

    // Assert
    assertThat(desktop.subAgents()).hasSize(1);
    assertThat(desktop.thinking()).containsExactly("хм");
    assertThat(desktop.content()).containsExactly("Привет");
    assertThat(terminal.plainText()).isEmpty();
  }
}
