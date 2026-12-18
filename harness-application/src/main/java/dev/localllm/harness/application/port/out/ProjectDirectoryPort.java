package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Tells a project from a chat by its working directory.
 */
public interface ProjectDirectoryPort {

  /**
   * Finds the project of a working directory.
   *
   * @param workingDirectory directory of the session
   * @return the normalized absolute directory; empty for the harness home and the chats
   *     directory, which are not projects
   */
  Optional<Path> project(Path workingDirectory);
}
