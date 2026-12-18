package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Rules files kept in memory; a project file applies only to its own directory.
 * {@link #CHATS} is not a project.
 */
public final class FakeInstructionsPort implements InstructionsPort {

  /** Directory of the chats, which has no project file. */
  public static final Path CHATS = Path.of("/harness/chats");

  private final List<InstructionSource> sources = new ArrayList<>();
  private final List<Path> requested = new ArrayList<>();
  private final Map<Path, String> written = new HashMap<>();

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

  @Override
  public Optional<Path> projectFile(Path workingDirectory) {
    return workingDirectory.equals(CHATS)
        ? Optional.empty() : Optional.of(workingDirectory.resolve("INIT.md"));
  }

  @Override
  public boolean exists(Path file) {
    return written.containsKey(file)
        || sources.stream().anyMatch(source -> source.path().equals(file));
  }

  @Override
  public void write(Path file, String text) {
    written.put(file, text);
  }

  /**
   * Files written through the port.
   *
   * @return written files by path
   */
  public Map<Path, String> written() {
    return Map.copyOf(written);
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
