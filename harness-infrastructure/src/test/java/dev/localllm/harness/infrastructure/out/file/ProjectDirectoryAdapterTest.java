package dev.localllm.harness.infrastructure.out.file;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.infrastructure.TestProperties;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectDirectoryAdapterTest {

  @TempDir
  private Path root;

  @Test
  void project_ProjectHomeAndChats_OnlyProjectIsOne() {
    // Arrange
    Path home = root.resolve("home");
    ProjectDirectoryAdapter adapter =
        new ProjectDirectoryAdapter(TestProperties.create(home, false));

    // Act & Assert
    assertThat(adapter.project(root.resolve("app/./"))).contains(root.resolve("app"));
    assertThat(adapter.project(home)).isEmpty();
    assertThat(adapter.project(home.resolve("chats/"))).isEmpty();
  }
}
