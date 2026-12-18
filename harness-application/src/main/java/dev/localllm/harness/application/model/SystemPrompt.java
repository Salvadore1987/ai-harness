package dev.localllm.harness.application.model;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The system prompt of one turn, rebuilt for every turn and never stored.
 *
 * @param sections non-empty sections in the order they are sent
 * @param instructions rules files that went into the prompt
 */
public record SystemPrompt(List<PromptSection> sections, List<InstructionFile> instructions) {

  private static final String SEPARATOR = "\n\n";

  /**
   * Makes the lists immutable.
   *
   * @param sections prompt sections
   * @param instructions rules files
   */
  public SystemPrompt {
    sections = List.copyOf(sections);
    instructions = List.copyOf(instructions);
  }

  /**
   * Joins the sections into the text of the system message.
   *
   * @return prompt text, empty if there are no sections
   */
  public String text() {
    return sections.stream().map(PromptSection::text).collect(Collectors.joining(SEPARATOR));
  }
}
