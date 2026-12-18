package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;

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
}
