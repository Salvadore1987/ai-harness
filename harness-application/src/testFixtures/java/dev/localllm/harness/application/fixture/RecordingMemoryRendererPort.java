package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.MemoryDocument;
import dev.localllm.harness.application.port.out.MemoryRendererPort;

/**
 * Records the exported memory and answers a fixed document.
 */
public final class RecordingMemoryRendererPort implements MemoryRendererPort {

  /** Text returned for every document. */
  public static final String DOCUMENT = "# Память\n";

  private final List<MemoryDocument> rendered = new ArrayList<>();

  @Override
  public String render(MemoryDocument document) {
    rendered.add(document);
    return DOCUMENT;
  }

  /**
   * Documents rendered so far.
   *
   * @return documents, oldest first
   */
  public List<MemoryDocument> rendered() {
    return List.copyOf(rendered);
  }
}
