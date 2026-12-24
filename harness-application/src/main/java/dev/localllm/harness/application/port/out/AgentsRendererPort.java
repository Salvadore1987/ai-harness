package dev.localllm.harness.application.port.out;

import dev.localllm.harness.application.model.AgentsDocument;

/**
 * Formats a description of agents for people.
 */
public interface AgentsRendererPort {

  /**
   * Formats the agents.
   *
   * @param document agents to describe
   * @return the document text, which is not an agent file
   */
  String render(AgentsDocument document);
}
