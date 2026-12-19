package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.port.out.EmbeddingPort;

/**
 * Embeds every text as the same unit vector and records the texts.
 */
public final class FakeEmbeddingPort implements EmbeddingPort {

  /** Profile the fake starts with. */
  public static final EmbeddingProfile PROFILE =
      new EmbeddingProfile("ollama", "qwen3-embedding:0.6b", 4, "", "");

  private final List<String> embedded = new ArrayList<>();
  private volatile EmbeddingProfile profile = PROFILE;
  private volatile Runnable onEmbed = () -> { };

  @Override
  public synchronized List<float[]> embedDocuments(List<String> texts) {
    embedded.addAll(texts);
    onEmbed.run();
    return texts.stream().map(text -> vector()).toList();
  }

  @Override
  public float[] embedQuery(String text) {
    return vector();
  }

  @Override
  public EmbeddingProfile profile() {
    return profile;
  }

  /**
   * Switches the active model.
   *
   * @param active the new profile
   */
  public void use(EmbeddingProfile active) {
    this.profile = active;
  }

  /**
   * Runs an action after every embedding call, such as a cancellation.
   *
   * @param action the action
   */
  public void onEmbed(Runnable action) {
    this.onEmbed = action;
  }

  /**
   * Texts embedded so far.
   *
   * @return texts in order
   */
  public synchronized List<String> embedded() {
    return List.copyOf(embedded);
  }

  private float[] vector() {
    float[] vector = new float[profile.dimensions()];
    vector[0] = 1;
    return vector;
  }
}
