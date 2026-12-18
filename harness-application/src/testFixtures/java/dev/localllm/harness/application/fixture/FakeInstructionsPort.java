package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Rules files kept in memory; a project file applies only to its own directory.
 */
public final class FakeInstructionsPort implements InstructionsPort {

  private final List<InstructionSource> sources = new ArrayList<>();
  private final List<Path> requested = new ArrayList<>();

  /**
   * Adds the global rules file.
   *
   * @param content file text
   * @return this fake
   */
  public FakeInstructionsPort withGlobal(String content) {
    sources.add(new InstructionSource(
        InstructionScope.GLOBAL, Path.of("/harness/INIT.md"), content));
    return this;
  }

  /**
   * Adds the rules file of a project.
   *
   * @param directory project directory
   * @param content file text
   * @return this fake
   */
  public FakeInstructionsPort withProject(Path directory, String content) {
    sources.add(new InstructionSource(
        InstructionScope.PROJECT, directory.resolve("INIT.md"), content));
    return this;
  }

  @Override
  public List<InstructionSource> load(Path workingDirectory) {
    requested.add(workingDirectory);
    return sources.stream()
        .filter(source -> source.scope() == InstructionScope.GLOBAL
            || source.path().equals(workingDirectory.resolve("INIT.md")))
        .toList();
  }

  /**
   * Directories the rules were read for, oldest first.
   *
   * @return requested directories
   */
  public List<Path> requested() {
    return List.copyOf(requested);
  }
}
