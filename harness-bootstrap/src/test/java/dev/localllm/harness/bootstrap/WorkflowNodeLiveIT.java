package dev.localllm.harness.bootstrap;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.TurnCancellation;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A review node on real models: it reads a file with a mistake, chooses one of two outcomes and
 * leaves no session behind.
 *
 * <p>Started with {@code ./gradlew :harness-bootstrap:test -PincludeTags=live} for Ollama and
 * {@code -PincludeTags=live-claude-code} for the installed and signed-in {@code claude}.
 */
@SpringBootTest(
    classes = HarnessApplication.class,
    properties = {"harness.cli.enabled=false", "harness.home=build/test-workflow-live-home"})
class WorkflowNodeLiveIT {

  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");

  @TempDir
  private Path project;

  @Autowired
  private NodeExecutor executor;

  @Autowired
  private SessionCatalogPort sessions;

  @Autowired
  private ProviderCatalogPort providers;

  @Autowired
  private SaveProviderUseCase saveProvider;

  @Test
  @Tag("live")
  void execute_ReviewOnOllama_FindsTheMistakeAndChoosesTheOutcome() throws IOException {
    review("ollama", "qwen3.5:27b");
  }

  @Test
  @Tag("live-claude-code")
  void execute_ReviewOnClaudeCode_FindsTheMistakeAndChoosesTheOutcome() throws IOException {
    if (providers.find(CLAUDE_CODE).isEmpty()) {
      saveProvider.execute(new SaveProviderCommand(SaveProviderCommand.Mode.CREATE,
          new ProviderDraft(CLAUDE_CODE, "claude-code", null, null, "haiku", List.of(), Map.of(),
              null, Map.of("auth", "subscription"), null)));
    }
    review("claude-code", "haiku");
  }

  private void review(String provider, String model) throws IOException {
    // Arrange
    Files.writeString(project.resolve("Calc.java"),
        "class Calc {\n  int add(int a, int b) {\n    return a * b;\n  }\n}\n");
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    WorkflowNode node = new WorkflowNode(WorkflowNodeType.AGENT, provider, model, false,
        List.of("read_file"), "Review {{input}}: does every method do what its name says?",
        Map.of("approved", List.of("end"), "changes_requested", List.of("end")), null, null, null);

    // Act
    NodeResult result = executor.execute(
        new NodeVisit(SessionId.newId(), project, node, null, Map.of("input", "Calc.java")), output,
        new TurnCancellation().forSingleTurn());

    // Assert
    assertThat(result.outcome()).isEqualTo("changes_requested");
    assertThat(result.answer()).contains("add");
    assertThat(output.toolCalls()).extracting(ToolCall::name)
        .contains("read_file", "workflow_outcome");
    assertThat(sessions.list(project)).isEmpty();
  }
}
