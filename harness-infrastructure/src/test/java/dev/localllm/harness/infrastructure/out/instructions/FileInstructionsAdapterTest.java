package dev.localllm.harness.infrastructure.out.instructions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.infrastructure.TestProperties;

import static org.assertj.core.api.Assertions.assertThat;

class FileInstructionsAdapterTest {

  @TempDir
  private Path root;

  @Test
  void load_GlobalAndProjectFiles_ReturnsGlobalFirst() throws IOException {
    // Arrange
    Path home = root.resolve("home");
    Path project = root.resolve("project");
    write(home.resolve("INIT.md"), "Отвечай кратко.");
    write(project.resolve("INIT.md"), "Тесты: ./gradlew test");

    // Act
    List<InstructionSource> sources = adapter(home).load(project);

    // Assert
    assertThat(sources).containsExactly(
        new InstructionSource(InstructionScope.GLOBAL, home.resolve("INIT.md"),
            "Отвечай кратко."),
        new InstructionSource(InstructionScope.PROJECT, project.resolve("INIT.md"),
            "Тесты: ./gradlew test"));
  }

  @Test
  void load_ChatsDirectory_ReadsOnlyGlobalFile() throws IOException {
    // Arrange
    Path home = root.resolve("home");
    write(home.resolve("INIT.md"), "Отвечай кратко.");
    write(home.resolve("chats/INIT.md"), "не должно читаться");

    // Act
    List<InstructionSource> sources = adapter(home).load(home.resolve("chats"));

    // Assert
    assertThat(sources).extracting(InstructionSource::scope)
        .containsExactly(InstructionScope.GLOBAL);
  }

  @Test
  void load_HomeAsWorkingDirectory_DoesNotReadGlobalFileTwice() throws IOException {
    // Arrange
    Path home = root.resolve("home");
    write(home.resolve("INIT.md"), "Отвечай кратко.");

    // Act
    List<InstructionSource> sources = adapter(home).load(home);

    // Assert
    assertThat(sources).hasSize(1);
  }

  @Test
  void load_MissingBlankAndUnreadableFiles_AreSkipped() throws IOException {
    // Arrange
    Path home = root.resolve("home");
    Path project = root.resolve("project");
    write(home.resolve("INIT.md"), "  \n");
    Files.createDirectories(project.resolve("INIT.md"));

    // Act
    List<InstructionSource> sources = adapter(home).load(project);

    // Assert
    assertThat(sources).isEmpty();
  }

  private static FileInstructionsAdapter adapter(Path home) {
    return new FileInstructionsAdapter(TestProperties.create(home, false));
  }

  private static void write(Path file, String text) throws IOException {
    Files.createDirectories(file.getParent());
    Files.writeString(file, text, StandardCharsets.UTF_8);
  }
}
