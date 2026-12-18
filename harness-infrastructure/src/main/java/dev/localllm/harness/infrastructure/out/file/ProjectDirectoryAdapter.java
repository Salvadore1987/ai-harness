package dev.localllm.harness.infrastructure.out.file;

import java.nio.file.Path;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.out.ProjectDirectoryPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Every working directory is a project except the harness home and the chats directory, where
 * the desktop client starts chats.
 */
@Component
public class ProjectDirectoryAdapter implements ProjectDirectoryPort {

  private final Path home;
  private final Path chatsDirectory;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   */
  public ProjectDirectoryAdapter(HarnessProperties properties) {
    this.home = normalize(properties.home());
    this.chatsDirectory = normalize(properties.chatsDirectory());
  }

  @Override
  public Optional<Path> project(Path workingDirectory) {
    Path directory = normalize(workingDirectory);
    return directory.equals(home) || directory.equals(chatsDirectory)
        ? Optional.empty() : Optional.of(directory);
  }

  private static Path normalize(Path path) {
    return path.toAbsolutePath().normalize();
  }
}
