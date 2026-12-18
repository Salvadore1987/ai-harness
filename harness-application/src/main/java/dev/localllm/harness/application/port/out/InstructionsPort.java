package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.InstructionSource;

/**
 * Reads the {@code INIT.md} rules files.
 */
public interface InstructionsPort {

  /**
   * Reads the rules that apply in a directory: the global file first, then the file of the
   * project. Missing and blank files are left out; the chats directory has no project file.
   *
   * @param workingDirectory directory of the session
   * @return rules files, read fresh on every call
   */
  List<InstructionSource> load(Path workingDirectory);

  /**
   * Tells where the rules file of a project is.
   *
   * @param workingDirectory directory of the session
   * @return path of {@code INIT.md} in the directory; empty for the harness home and the chats
   *     directory, which are not projects
   */
  Optional<Path> projectFile(Path workingDirectory);

  /**
   * Tells whether a rules file exists.
   *
   * @param file absolute path of the file
   * @return whether it is a regular file
   */
  boolean exists(Path file);

  /**
   * Writes a rules file as UTF-8, replacing its contents.
   *
   * @param file absolute path of the file
   * @param text file contents
   */
  void write(Path file, String text);
}
