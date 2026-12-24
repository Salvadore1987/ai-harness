package dev.localllm.harness.infrastructure.out.agents;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.UnreadableAgentFileException;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.port.out.AgentFilePort;

/**
 * Reads agent files anywhere on the disk.
 */
@Component
public class AgentFileAdapter implements AgentFilePort {

  private final AgentFileParser parser;

  /**
   * Creates the adapter.
   *
   * @param parser reads an agent file
   */
  public AgentFileAdapter(AgentFileParser parser) {
    this.parser = parser;
  }

  @Override
  public String text(Path file) {
    try {
      return Files.readString(file);
    } catch (IOException e) {
      throw new UnreadableAgentFileException("нужен текст в UTF-8: " + e.getMessage());
    }
  }

  @Override
  public AgentDefinition definition(Path file) {
    try {
      return parser.parse(text(file));
    } catch (IllegalArgumentException e) {
      throw new UnreadableAgentFileException(String.valueOf(e.getMessage()));
    }
  }
}
