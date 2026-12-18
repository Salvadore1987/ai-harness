package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.SessionTranscript;
import dev.localllm.harness.application.port.out.TranscriptRendererPort;

/**
 * Renders a transcript as a fixed text and keeps what it was given.
 */
public final class RecordingTranscriptRendererPort implements TranscriptRendererPort {

  /** Text returned for every transcript. */
  public static final String DOCUMENT = "# exported\n";

  private final List<SessionTranscript> rendered = new ArrayList<>();

  @Override
  public String render(SessionTranscript transcript) {
    rendered.add(transcript);
    return DOCUMENT;
  }

  /**
   * Transcripts rendered so far, oldest first.
   *
   * @return rendered transcripts
   */
  public List<SessionTranscript> rendered() {
    return List.copyOf(rendered);
  }
}
