package dev.localllm.harness.infrastructure.out.permission;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;

import static org.assertj.core.api.Assertions.assertThat;

class JsonPermissionSettingsAdapterTest {

  private static final PermissionRule FETCH = new PermissionRule("http_fetch", null);
  private static final PermissionRule TESTS = new PermissionRule("run_command", "./gradlew test");

  @TempDir
  private Path project;
  private Path file;
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final JsonPermissionSettingsAdapter adapter = new JsonPermissionSettingsAdapter(output);

  @BeforeEach
  void setUp() throws IOException {
    file = Files.createDirectory(project.resolve(".harness")).resolve("settings.json");
  }

  @Test
  void load_NoFile_HasNoRulesAndNoWarning() {
    // Act
    PermissionRules rules = adapter.load(project);

    // Assert
    assertThat(rules).isEqualTo(PermissionRules.NONE);
    assertThat(output.warnings()).isEmpty();
  }

  @Test
  void load_ValidFile_ReadsBothLists() throws IOException {
    // Arrange
    Files.writeString(file, """
        {"permissions": {"allow": ["http_fetch"], "ask": ["run_command(docker *)"]}}""");

    // Act
    PermissionRules rules = adapter.load(project);

    // Assert
    assertThat(rules.allow()).containsExactly(FETCH);
    assertThat(rules.isDangerous("docker ps")).isTrue();
    assertThat(output.warnings()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "", "{", "[]", "{} {}", "{\"permissions\": []}", "{\"permissions\": {\"allow\": \"x\"}}",
      "{\"permissions\": {\"allow\": [\"http_fetch\", 5]}}",
      "{\"permissions\": {\"allow\": [\"http_fetch\"], \"ask\": [\"write_file(x)\"]}}"})
  void loadAndAllow_BrokenFile_AllowsNothingWarnsOnceAndKeepsTheFile(String text)
      throws IOException {
    // Arrange
    Files.writeString(file, text);

    // Act
    PermissionRules rules = adapter.load(project);
    adapter.load(project);
    int warningsOfLoad = output.warnings().size();
    adapter.allow(project, FETCH);

    // Assert
    assertThat(rules.allow()).isEmpty();
    assertThat(warningsOfLoad).isOne();
    assertThat(output.warnings().getLast()).contains("http_fetch не сохранено");
    assertThat(file).hasContent(text);
  }

  @Test
  void load_MistakeInAllow_KeepsValidAskRules() throws IOException {
    // Arrange
    Files.writeString(file, """
        {"permissions": {"allow": [5], "ask": ["run_command(docker *)"]}}""");

    // Act & Assert
    assertThat(adapter.load(project).isDangerous("docker ps")).isTrue();
  }

  @Test
  void allow_NoFile_CreatesIt() throws IOException {
    // Arrange
    Files.delete(file.getParent());

    // Act
    adapter.allow(project, TESTS);

    // Assert
    assertThat(adapter.load(project).allow()).containsExactly(TESTS);
    assertThat(output.warnings()).isEmpty();
  }

  @Test
  void allow_ExistingFile_AppendsOnceAndKeepsOtherFields() throws IOException {
    // Arrange
    Files.writeString(file, """
        {"theme": {"size": 1.10}, "permissions": {"mode": "x", "allow": ["http_fetch"],
         "ask": ["run_command(docker *)"]}}""");

    // Act
    adapter.allow(project, TESTS);
    adapter.allow(project, TESTS);

    // Assert
    JsonNode expected = JsonMapper.shared().readTree("""
        {"theme": {"size": 1.10}, "permissions": {"mode": "x",
         "allow": ["http_fetch", "run_command(./gradlew test)"],
         "ask": ["run_command(docker *)"]}}""");
    assertThat(JsonMapper.shared().readTree(Files.readString(file))).isEqualTo(expected);
  }

  @Test
  void allow_FileIsALink_WritesToItsTarget() throws IOException {
    // Arrange
    Path target = Files.writeString(project.resolve("shared.json"), "{}");
    Files.createSymbolicLink(file, target);

    // Act
    adapter.allow(project, FETCH);

    // Assert
    assertThat(file).isSymbolicLink();
    assertThat(target).content().contains("http_fetch");
  }
}
