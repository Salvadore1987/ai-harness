package dev.localllm.harness.application.port.out;

import dev.localllm.harness.application.model.MemoryDocument;

/**
 * Formats exported memory as a document.
 */
public interface MemoryRendererPort {

  /**
   * Formats the memory.
   *
   * @param document entries to export
   * @return the document text
   */
  String render(MemoryDocument document);
}
