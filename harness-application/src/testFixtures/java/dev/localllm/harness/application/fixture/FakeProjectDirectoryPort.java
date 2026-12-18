package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.Optional;

import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Every directory is a project except {@link FakeInstructionsPort#CHATS}.
 */
public final class FakeProjectDirectoryPort implements ProjectDirectoryPort {

  @Override
  public Optional<Path> project(Path workingDirectory) {
    return workingDirectory.equals(FakeInstructionsPort.CHATS)
        ? Optional.empty() : Optional.of(workingDirectory.normalize());
  }
}
