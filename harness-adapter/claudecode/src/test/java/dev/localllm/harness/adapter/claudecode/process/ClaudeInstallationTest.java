package dev.localllm.harness.adapter.claudecode.process;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

@DisabledOnOs(OS.WINDOWS)
class ClaudeInstallationTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  @TempDir
  private Path directory;

  @Test
  void locate_ConfiguredExecutable_ReturnsItWithoutLookingFurther() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("own/claude"), "echo 1.0");
    ClaudeInstallation installation = installation(Map.of("PATH", "/nonexistent"));

    // Act & Assert
    assertThat(installation.locate(claude.toString())).hasValue(claude);
  }

  @Test
  void locate_ConfiguredPathInHome_ExpandsTheTilde() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("bin/claude"), "echo 1.0");
    ClaudeInstallation installation = installation(Map.of("HOME", directory.toString()));

    // Act & Assert
    assertThat(installation.locate("~/bin/claude")).hasValue(claude);
  }

  @Test
  void locate_ConfiguredPathNotExecutable_ReturnsEmpty() throws IOException {
    // Arrange
    Path notExecutable = Files.writeString(directory.resolve("claude"), "text");
    Path onPath = script(directory.resolve("path/claude"), "echo 1.0");
    ClaudeInstallation installation =
        installation(Map.of("PATH", onPath.getParent().toString()));

    // Act & Assert
    assertThat(installation.locate(notExecutable.toString())).isEmpty();
  }

  @Test
  void locate_NothingConfigured_TakesTheFirstOnPath() throws IOException {
    // Arrange
    Path first = script(directory.resolve("a/claude"), "echo a");
    script(directory.resolve("b/claude"), "echo b");
    Files.createDirectories(directory.resolve("empty"));
    String path = String.join(":", directory.resolve("empty").toString(),
        first.getParent().toString(), directory.resolve("b").toString());

    // Act & Assert
    assertThat(installation(Map.of("PATH", path)).locate(null)).hasValue(first);
  }

  @Test
  void locate_NotOnPath_AsksTheLoginShell() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("login/claude"), "echo 1.0");
    Path shell = script(directory.resolve("shell"),
        "echo 'Welcome!'\necho '" + claude + "'");
    ClaudeInstallation installation =
        installation(Map.of("PATH", "/nonexistent", "SHELL", shell.toString()));

    // Act & Assert
    assertThat(installation.locate(null)).hasValue(claude);
  }

  @Test
  void locate_LoginShellFindsNothing_ReturnsEmpty() throws IOException {
    // Arrange
    Path shell = script(directory.resolve("shell"), "exit 1");
    ClaudeInstallation installation =
        installation(Map.of("PATH", "/nonexistent", "SHELL", shell.toString()));

    // Act & Assert
    assertThat(installation.locate(null)).isEmpty();
  }

  @Test
  void version_ProgramAnswers_ReturnsTheFirstLine() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("claude"),
        "[ \"$1\" = --version ] && echo '2.1.353 (Claude Code)' && echo more");

    // Act & Assert
    assertThat(installation(Map.of()).version(claude)).hasValue("2.1.353 (Claude Code)");
  }

  @Test
  void version_ProgramFails_ReturnsEmpty() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("claude"), "echo broken\nexit 2");

    // Act & Assert
    assertThat(installation(Map.of()).version(claude)).isEmpty();
  }

  @Test
  void version_ProgramHangs_ReturnsEmptyAfterTheTimeout() throws IOException {
    // Arrange
    Path claude = script(directory.resolve("claude"), "sleep 30");
    ClaudeInstallation installation =
        new ClaudeInstallation(Map.of(), Duration.ofMillis(300));

    // Act & Assert
    assertThat(installation.version(claude)).isEmpty();
  }

  private static ClaudeInstallation installation(Map<String, String> environment) {
    return new ClaudeInstallation(environment, TIMEOUT);
  }

  private static Path script(Path path, String body) throws IOException {
    Files.createDirectories(path.getParent());
    Files.writeString(path, "#!/bin/sh\n" + body + "\n", StandardCharsets.UTF_8);
    Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"));
    return path;
  }
}
