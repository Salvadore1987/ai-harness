package dev.localllm.harness.infrastructure.out.instructions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.port.out.InstructionsPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Reads {@code <harness home>/INIT.md} and {@code INIT.md} in the working directory as UTF-8.
 *
 * <p>Parent directories are not searched. The harness home and the chats directory are not
 * projects, so they have no project file. A file that cannot be read is skipped and logged.
 */
@Component
public class FileInstructionsAdapter implements InstructionsPort {

  /** Name of the rules file. */
  public static final String FILE_NAME = "INIT.md";

  private static final Logger log = LoggerFactory.getLogger(FileInstructionsAdapter.class);

  private final Path home;
  private final Path globalFile;
  private final Path chatsDirectory;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   */
  public FileInstructionsAdapter(HarnessProperties properties) {
    this.home = normalize(properties.home());
    this.globalFile = normalize(properties.globalInstructionsFile());
    this.chatsDirectory = normalize(properties.chatsDirectory());
  }

  @Override
  public List<InstructionSource> load(Path workingDirectory) {
    List<InstructionSource> sources = new ArrayList<>(2);
    read(InstructionScope.GLOBAL, globalFile).ifPresent(sources::add);
    projectFile(workingDirectory)
        .flatMap(file -> read(InstructionScope.PROJECT, file))
        .ifPresent(sources::add);
    return sources;
  }

  @Override
  public Optional<Path> projectFile(Path workingDirectory) {
    Path directory = normalize(workingDirectory);
    return directory.equals(home) || directory.equals(chatsDirectory)
        ? Optional.empty() : Optional.of(directory.resolve(FILE_NAME));
  }

  @Override
  public boolean exists(Path file) {
    return Files.isRegularFile(file);
  }

  @Override
  public void write(Path file, String text) {
    try {
      Files.writeString(file, text, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
    }
  }

  private static Optional<InstructionSource> read(InstructionScope scope, Path file) {
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try {
      String content = Files.readString(file, StandardCharsets.UTF_8);
      return content.isBlank()
          ? Optional.empty() : Optional.of(new InstructionSource(scope, file, content));
    } catch (IOException e) {
      log.warn("Skipping rules file {}: {}", file, e.getMessage());
      return Optional.empty();
    }
  }

  private static Path normalize(Path path) {
    return path.toAbsolutePath().normalize();
  }
}
