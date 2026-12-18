package dev.localllm.harness.application.port.out;

import dev.localllm.harness.application.model.SessionTranscript;

/**
 * Turns a session transcript into a document.
 */
public interface TranscriptRendererPort {

  /**
   * Renders the whole transcript; every entry it holds is rendered.
   *
   * @param transcript session to render
   * @return Markdown document
   */
  String render(SessionTranscript transcript);
}
