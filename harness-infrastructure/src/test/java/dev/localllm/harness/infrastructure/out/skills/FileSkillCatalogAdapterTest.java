package dev.localllm.harness.infrastructure.out.skills;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.SkillSource;
import dev.localllm.harness.infrastructure.TestProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class FileSkillCatalogAdapterTest {

  @TempDir
  private Path root;

  private Path home;
  private Path project;
  private FileSkillCatalogAdapter adapter;

  @BeforeEach
  void setUp() {
    home = root.resolve("home");
    project = root.resolve("app");
    adapter = new FileSkillCatalogAdapter(
        TestProperties.create(home, false), new SkillFileParser());
  }

  @Test
  void list_ValidFrontmatter_ReadsNameAndDescription() throws IOException {
    // Arrange
    Path folder = write(home.resolve("skills"), "review", """
        ---
        name: review
        description: >
          Review a change
          for bugs
        allowed-tools: Read
        ---
        # Шаги
        1. Прочитай diff
        """);

    // Act
    List<SkillDescriptor> skills = adapter.list(null);

    // Assert
    assertThat(skills).containsExactly(new SkillDescriptor(
        "review", "Review a change for bugs", SkillSource.GLOBAL, folder));
  }

  @Test
  void list_WithoutDescriptionOrWithInvalidName_SkipsThem() throws IOException {
    // Arrange
    Path skills = home.resolve("skills");
    write(skills, "no-description", "---\nname: no-description\n---\nТекст\n");
    write(skills, "bad-name", "---\nname: Bad_Name\ndescription: x\n---\nТекст\n");
    write(skills, "no-frontmatter", "Просто текст\n");
    write(skills, "broken-yaml", "---\nname: [oops\ndescription: x\n---\n");
    write(skills, "ok", "---\nname: ok\ndescription: Works\n---\n");

    // Act
    List<SkillDescriptor> result = adapter.list(null);

    // Assert
    assertThat(result).extracting(SkillDescriptor::name).containsExactly("ok");
  }

  @Test
  void list_ProjectSkillWithGlobalName_ReplacesGlobalOne() throws IOException {
    // Arrange
    write(home.resolve("skills"), "review", "---\nname: review\ndescription: Global\n---\n");
    write(home.resolve("skills"), "commit", "---\nname: commit\ndescription: Commit\n---\n");
    write(project.resolve(".harness/skills"), "review",
        "---\nname: review\ndescription: Project\n---\n");

    // Act
    List<SkillDescriptor> withProject = adapter.list(project);
    List<SkillDescriptor> globalOnly = adapter.list(null);

    // Assert
    assertThat(withProject).extracting(SkillDescriptor::name, SkillDescriptor::description)
        .containsExactly(
            tuple("commit", "Commit"),
            tuple("review", "Project"));
    assertThat(globalOnly).extracting(SkillDescriptor::description)
        .containsExactly("Commit", "Global");
  }

  @Test
  void list_ChangedFile_ReadsItAgain() throws IOException {
    // Arrange
    Path folder = write(home.resolve("skills"), "review",
        "---\nname: review\ndescription: Old\n---\n");
    adapter.list(null);
    Path file = folder.resolve("SKILL.md");
    Files.writeString(file, "---\nname: review\ndescription: New\n---\n", StandardCharsets.UTF_8);
    Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(60)));

    // Act
    List<SkillDescriptor> skills = adapter.list(null);

    // Assert
    assertThat(skills).extracting(SkillDescriptor::description).containsExactly("New");
  }

  @Test
  void load_SkillWithFiles_ReturnsBodyAndOtherFiles() throws IOException {
    // Arrange
    Path folder = write(home.resolve("skills"), "release",
        "---\nname: release\ndescription: Release\n---\n\nШаги релиза\n");
    Files.createDirectories(folder.resolve("scripts"));
    Files.writeString(folder.resolve("scripts/bump.sh"), "echo", StandardCharsets.UTF_8);
    Files.writeString(folder.resolve("CHECKLIST.md"), "- [ ]", StandardCharsets.UTF_8);

    // Act
    Optional<Skill> skill = adapter.load("release", null);

    // Assert
    assertThat(skill).hasValueSatisfying(loaded -> {
      assertThat(loaded.body()).isEqualTo("Шаги релиза");
      assertThat(loaded.files()).containsExactly("CHECKLIST.md", "scripts/bump.sh");
    });
    assertThat(adapter.load("missing", null)).isEmpty();
  }

  private static Path write(Path skills, String folder, String content) throws IOException {
    Path directory = skills.resolve(folder);
    Files.createDirectories(directory);
    Files.writeString(directory.resolve("SKILL.md"), content, StandardCharsets.UTF_8);
    return directory.toAbsolutePath().normalize();
  }
}
