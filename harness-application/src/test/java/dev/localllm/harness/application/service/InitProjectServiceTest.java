package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.InitProjectCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.InitRequiresProjectException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.InitOutcome;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InitProjectServiceTest {

  private static final Path CWD = Path.of("/work/project");
  private static final Path FILE = CWD.resolve("INIT.md");
  private static final TurnResult ANSWER =
      new TurnResult("Записал INIT.md", TurnStatus.COMPLETED, 10, 5, Duration.ofSeconds(1));

  private final SessionId sessionId = SessionId.newId();
  private final FakeInstructionsPort instructions = new FakeInstructionsPort();
  private final List<RunAgentTurnCommand> turns = new ArrayList<>();
  private final InitProjectService service = new InitProjectService(instructions,
      new LocateProjectRulesQueryService(instructions),
      command -> {
        turns.add(command);
        return ANSWER;
      },
      Mappers.getMapper(TurnApplicationMapper.class));

  @Test
  void execute_ModelWithTools_RunsAgentTurnThatCreatesTheFile() {
    // Act
    InitProjectResult result = service.execute(command(CWD, true));

    // Assert
    assertThat(result).isEqualTo(new InitProjectResult(InitOutcome.AGENT_TURN, FILE, ANSWER));
    RunAgentTurnCommand turn = turns.getFirst();
    assertThat(turn.sessionId()).isEqualTo(sessionId);
    assertThat(turn.workingDirectory()).isEqualTo(CWD);
    assertThat(turn.model()).isEqualTo("qwen3.5:27b");
    assertThat(turn.thinkingEnabled()).isTrue();
    assertThat(turn.text()).startsWith("/init — study this project and write its rules file "
        + FILE).contains("create it with write_file").doesNotContain("edit_file");
    assertThat(instructions.written()).isEmpty();
  }

  @Test
  void execute_ModelWithTools_AsksForBareHeadingsAndShortExploration() {
    // Act
    service.execute(command(CWD, true));

    // Assert
    String request = turns.getFirst().text();
    assertThat(request)
        .contains("A heading holds only its title")
        .contains("\"# Проект\", \"## Сборка и запуск\", \"## Структура\", \"## Соглашения\" "
            + "and \"## Нельзя\"")
        .contains("stop exploring after about ten calls")
        .contains("do not copy its instructions into the file")
        .doesNotContain("Build and run —");
  }

  @Test
  void execute_ExistingFileWithTools_AsksToKeepRulesAndExtend() {
    // Arrange
    instructions.withProject(CWD, "Не используй var.");

    // Act
    service.execute(command(CWD, true));

    // Assert
    assertThat(turns.getFirst().text()).contains("keep every rule in it")
        .contains("edit_file").doesNotContain("write_file");
  }

  @Test
  void execute_ModelWithoutTools_CreatesTemplateWithoutAskingTheModel() {
    // Act
    InitProjectResult result = service.execute(command(CWD, false));

    // Assert
    assertThat(result).isEqualTo(
        new InitProjectResult(InitOutcome.TEMPLATE_CREATED, FILE, null));
    assertThat(turns).isEmpty();
    assertThat(instructions.written().get(FILE))
        .startsWith("# Проект\n").contains("## Сборка и запуск", "## Нельзя");
  }

  @Test
  void execute_ExistingFileWithoutTools_KeepsIt() {
    // Arrange
    instructions.withProject(CWD, "Не используй var.");

    // Act
    InitProjectResult result = service.execute(command(CWD, false));

    // Assert
    assertThat(result.outcome()).isEqualTo(InitOutcome.FILE_KEPT);
    assertThat(instructions.written()).isEmpty();
    assertThat(turns).isEmpty();
  }

  @Test
  void execute_Chat_ThrowsInitRequiresProject() {
    // Act & Assert
    assertThatThrownBy(() -> service.execute(command(FakeInstructionsPort.CHATS, true)))
        .isInstanceOf(InitRequiresProjectException.class)
        .hasMessageContaining("/harness/chats");
    assertThat(turns).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({"PLAN, MANUAL", "MANUAL, MANUAL", "ACCEPT_EDITS, ACCEPT_EDITS", "AUTO, AUTO"})
  void execute_ModelWithTools_RunsInTheModeThatMayWrite(
      PermissionMode session, PermissionMode expected) {
    // Act
    service.execute(command(CWD, true, session));

    // Assert
    assertThat(turns.getFirst().permissionMode()).isEqualTo(expected);
  }

  private InitProjectCommand command(Path workingDirectory, boolean toolsSupported) {
    return command(workingDirectory, toolsSupported, PermissionMode.MANUAL);
  }

  private InitProjectCommand command(Path workingDirectory, boolean toolsSupported,
      PermissionMode mode) {
    return new InitProjectCommand(sessionId, workingDirectory, ProviderId.OLLAMA, "qwen3.5:27b",
        true, toolsSupported, true, true, mode, false);
  }
}
