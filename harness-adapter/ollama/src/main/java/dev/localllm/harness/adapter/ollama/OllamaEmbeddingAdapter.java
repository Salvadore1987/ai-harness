package dev.localllm.harness.adapter.ollama;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

import org.jspecify.annotations.Nullable;
import org.springframework.ai.embedding.EmbeddingModel;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.application.exception.EmbeddingModelNotFoundException;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.port.out.EmbeddingPort;

/**
 * Embeds the knowledge base through {@code /api/embed} of Ollama.
 *
 * <p>Documents go in batches of {@code harness.knowledge.batch-size}; an interrupted thread stops
 * before the next batch with a {@link CancellationException}. Vectors are scaled to unit length,
 * so the index compares them by a dot product. The dimensions of the model are learned from its
 * first answer.
 */
public class OllamaEmbeddingAdapter implements EmbeddingPort {

  /** Provider named in the profile of the collections. */
  public static final String PROVIDER = "ollama";

  /** Text embedded only to learn the dimensions of the model. */
  private static final String PROBE = "dimensions";

  private final EmbeddingModel embeddingModel;
  private final OllamaProperties.Knowledge settings;
  private final OllamaErrorTranslator errorTranslator;
  private volatile @Nullable EmbeddingProfile profile;

  /**
   * Creates the adapter.
   *
   * @param embeddingModel Spring AI embedding model of the configured Ollama model
   * @param settings embedding model, batch size, prefix and instruction
   * @param errorTranslator translates client failures
   */
  public OllamaEmbeddingAdapter(EmbeddingModel embeddingModel,
      OllamaProperties.Knowledge settings, OllamaErrorTranslator errorTranslator) {
    this.embeddingModel = embeddingModel;
    this.settings = settings;
    this.errorTranslator = errorTranslator;
  }

  @Override
  public List<float[]> embedDocuments(List<String> texts) {
    List<float[]> vectors = new ArrayList<>(texts.size());
    for (int from = 0; from < texts.size(); from += settings.batchSize()) {
      if (Thread.currentThread().isInterrupted()) {
        throw new CancellationException("Embedding was cancelled");
      }
      List<String> batch = texts.subList(from, Math.min(from + settings.batchSize(), texts.size()))
          .stream()
          .map(text -> settings.documentPrefix() + text)
          .toList();
      vectors.addAll(embed(batch));
    }
    return vectors;
  }

  @Override
  public float[] embedQuery(String text) {
    return embed(List.of(settings.queryInstruction() + text)).getFirst();
  }

  @Override
  public EmbeddingProfile profile() {
    EmbeddingProfile known = profile;
    if (known != null) {
      return known;
    }
    return profileOf(embed(List.of(PROBE)).getFirst());
  }

  private List<float[]> embed(List<String> texts) {
    List<float[]> vectors;
    try {
      vectors = embeddingModel.embed(texts);
    } catch (RuntimeException e) {
      if (errorTranslator.isNotFound(e)) {
        throw new EmbeddingModelNotFoundException(settings.embeddingModel());
      }
      throw errorTranslator.translateRestFailure(e);
    }
    vectors.forEach(OllamaEmbeddingAdapter::normalize);
    if (profile == null && !vectors.isEmpty()) {
      profileOf(vectors.getFirst());
    }
    return vectors;
  }

  private EmbeddingProfile profileOf(float[] vector) {
    EmbeddingProfile learned = new EmbeddingProfile(PROVIDER, settings.embeddingModel(),
        vector.length, settings.documentPrefix(), settings.queryInstruction());
    profile = learned;
    return learned;
  }

  private static void normalize(float[] vector) {
    double sum = 0;
    for (float value : vector) {
      sum += value * value;
    }
    if (sum == 0) {
      return;
    }
    float scale = (float) (1 / Math.sqrt(sum));
    for (int i = 0; i < vector.length; i++) {
      vector[i] *= scale;
    }
  }
}
