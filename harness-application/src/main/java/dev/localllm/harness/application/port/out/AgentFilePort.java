package dev.localllm.harness.application.port.out;

import java.nio.file.Path;

import dev.localllm.harness.application.model.AgentDefinition;

/**
 * Reads a single agent file, also one outside the catalog.
 */
public interface AgentFilePort {

  /**
   * Reads the text of a file as it is.
   *
   * @param file absolute path of the file
   * @return its text
   * @throws dev.localllm.harness.application.exception.UnreadableAgentFileException if there is no
   *     such text file
   */
  String text(Path file);

  /**
   * Reads the agent of a file.
   *
   * @param file absolute path of the file
   * @return the agent, maybe with mistakes
   * @throws dev.localllm.harness.application.exception.UnreadableAgentFileException if the file
   *     is not an agent file
   */
  AgentDefinition definition(Path file);
}
