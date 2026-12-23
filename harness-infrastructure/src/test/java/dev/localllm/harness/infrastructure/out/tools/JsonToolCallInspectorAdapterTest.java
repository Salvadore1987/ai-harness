package dev.localllm.harness.infrastructure.out.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.AgentTask;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.ToolCall;

import static org.assertj.core.api.Assertions.assertThat;

class JsonToolCallInspectorAdapterTest {

  private final JsonToolCallInspectorAdapter inspector = new JsonToolCallInspectorAdapter();

  @TempDir
  private Path root;
  private Path project;

  @BeforeEach
  void setUp() throws IOException {
    project = Files.createDirectories(root.resolve("project"));
    Files.createDirectories(project.resolve("src"));
    Files.createDirectories(root.resolve("other"));
  }

  @ParameterizedTest
  @CsvSource({
      "a.txt, PROJECT",
      "new/deep/a.txt, PROJECT",
      "src/../a.txt, PROJECT",
      "../other/a.txt, OUTSIDE",
      "src/../../other/a.txt, OUTSIDE",
      "../project-2/a.txt, OUTSIDE",
      "/etc/hosts, OUTSIDE",
      ".harness/settings.json, PERMISSION_SETTINGS",
      ".HARNESS/Settings.json, PERMISSION_SETTINGS",
      "src/../.harness/settings.json, PERMISSION_SETTINGS",
      ".harness/skills/a.md, PROJECT"})
  void location_Path_IsResolvedLikeTheToolDoes(String path, FileLocation expected) {
    // Act
    FileLocation location = inspector.location(write(path), project);

    // Assert
    assertThat(location).isEqualTo(expected);
  }

  @Test
  void outcome_Call_IsReadFromItsArguments() {
    // Act / Assert
    assertThat(inspector.outcome(
        new ToolCall("c", "workflow_outcome", "{\"outcome\":\"rework\"}"))).contains("rework");
    assertThat(inspector.outcome(new ToolCall("c", "workflow_outcome", "rework"))).isEmpty();
  }

  @Test
  void agentTask_Call_NeedsBothArguments() {
    // Act & Assert
    assertThat(inspector.agentTask(new ToolCall("c", "agent_run",
        "{\"agent\":\" reviewer\",\"task\":\"Check\"}")))
        .contains(new AgentTask("reviewer", "Check"));
    assertThat(inspector.agentTask(new ToolCall("c", "agent_run", "{\"agent\":\"a\"}")))
        .isEmpty();
    assertThat(inspector.agentTask(new ToolCall("c", "agent_run",
        "{\"agent\":\"a\",\"task\":\" \"}"))).isEmpty();
  }

  @Test
  void location_AbsolutePathInsideTheProject_IsInTheProject() {
    // Act
    FileLocation location = inspector.location(write(project.resolve("a.txt").toString()), project);

    // Assert
    assertThat(location).isEqualTo(FileLocation.PROJECT);
  }

  @Test
  void location_LinkOutOfTheProject_IsOutside() throws IOException {
    // Arrange
    Files.createSymbolicLink(project.resolve("dir"), root.resolve("other"));
    Files.writeString(root.resolve("other/b.txt"), "b");
    Files.createSymbolicLink(project.resolve("file"), root.resolve("other/b.txt"));
    Files.createSymbolicLink(project.resolve("dangling"), root.resolve("other/missing.txt"));

    // Act / Assert
    assertThat(inspector.location(write("dir/new/a.txt"), project))
        .isEqualTo(FileLocation.OUTSIDE);
    assertThat(inspector.location(write("file"), project)).isEqualTo(FileLocation.OUTSIDE);
    assertThat(inspector.location(write("dangling"), project)).isEqualTo(FileLocation.OUTSIDE);
  }

  @Test
  void location_LinkToTheSettings_IsTheSettings() throws IOException {
    // Arrange
    Files.createDirectories(project.resolve(".harness"));
    Files.createSymbolicLink(project.resolve("conf"), project.resolve(".harness"));

    // Act
    FileLocation location = inspector.location(write("conf/settings.json"), project);

    // Assert
    assertThat(location).isEqualTo(FileLocation.PERMISSION_SETTINGS);
  }

  @Test
  void location_ProjectOpenedThroughALink_IsInTheProject() throws IOException {
    // Arrange
    Path link = Files.createSymbolicLink(root.resolve("link"), project);

    // Act
    FileLocation location = inspector.location(write("src/a.txt"), link);

    // Assert
    assertThat(location).isEqualTo(FileLocation.PROJECT);
  }

  @Test
  void location_SaveAnswer_StripsThePathAndHasADefault() {
    // Act / Assert
    assertThat(inspector.location(new ToolCall("c", "save_answer", "{}"), project))
        .isEqualTo(FileLocation.PROJECT);
    assertThat(inspector.location(
        new ToolCall("c", "save_answer", "{\"path\":\" /etc/hosts\"}"), project))
        .isEqualTo(FileLocation.OUTSIDE);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "{}", "", "{\"path\":", "[]", "{\"path\":null}", "{\"path\":\"a\\u0000\"}"})
  void location_UnreadablePath_IsOutside(String arguments) {
    // Act
    FileLocation location =
        inspector.location(new ToolCall("c", "write_file", arguments), project);

    // Assert
    assertThat(location).isEqualTo(FileLocation.OUTSIDE);
  }

  @Test
  void command_Arguments_AreRead() {
    // Act / Assert
    assertThat(inspector.command(
        new ToolCall("c", "run_command", "{\"command\":\"ls -la\",\"timeoutSec\":5}")))
        .contains("ls -la");
    assertThat(inspector.plan(new ToolCall("c", "present_plan", "{\"plan\":\"1. Do\"}")))
        .contains("1. Do");
    assertThat(inspector.command(new ToolCall("c", "run_command", "{\"command\":")))
        .isEmpty();
  }

  private static ToolCall write(String path) {
    return new ToolCall("c", "write_file", JsonMapper.shared().createObjectNode()
        .put("path", path).put("content", "x").toString());
  }
}
