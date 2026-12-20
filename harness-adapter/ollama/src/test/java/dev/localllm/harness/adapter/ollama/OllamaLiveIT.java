package dev.localllm.harness.adapter.ollama;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs against the local Ollama with {@code qwen3.5:27b} and {@code qwen3-embedding:0.6b}.
 *
 * <p>Started with {@code ./gradlew test -PincludeTags=live}.
 */
@Tag("live")
class OllamaLiveIT {

  private static final String BASE_URL = "http://localhost:11434";

  @Test
  void stream_WithRealModel_DeliversFirstChunkLongBeforeTheEnd() {
    // Arrange
    OllamaChatAdapter adapter = OllamaTestSupport.chatAdapter(BASE_URL);
    List<Long> arrivals = new ArrayList<>();
    long startedAt = System.nanoTime();
    ChatRequest request = new ChatRequest(ProviderId.OLLAMA, OllamaTestSupport.MODEL,
        List.of(new ChatMessage(Role.USER, "Count from 1 to 30, one number per line.")), false);

    // Act
    ChatCompletion completion =
        adapter.stream(request, chunk -> arrivals.add(System.nanoTime() - startedAt));

    // Assert
    long total = System.nanoTime() - startedAt;
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.content()).contains("30");
    assertThat(arrivals).hasSizeGreaterThan(10);
    assertThat(arrivals.getFirst()).isLessThan(total / 2);
  }

  @Test
  void stream_WithThinkingEnabled_DeliversThinkingChunks() {
    // Arrange
    OllamaChatAdapter adapter = OllamaTestSupport.chatAdapter(BASE_URL);
    List<ChatChunk> chunks = new ArrayList<>();
    ChatRequest request = new ChatRequest(ProviderId.OLLAMA, OllamaTestSupport.MODEL,
        List.of(new ChatMessage(Role.USER, "Is 17 prime? Answer yes or no.")), true);

    // Act
    adapter.stream(request, chunks::add);

    // Assert
    assertThat(chunks).anyMatch(ChatChunk.Thinking.class::isInstance);
    assertThat(chunks).anyMatch(ChatChunk.Content.class::isInstance);
  }

  @Test
  void findModel_WithRealServer_ReportsThinkingAndTools() {
    // Arrange
    OllamaModelCatalogAdapter adapter = OllamaTestSupport.catalogAdapter(BASE_URL);

    // Act & Assert
    assertThat(adapter.findModel(OllamaTestSupport.MODEL))
        .hasValueSatisfying(model -> assertThat(model.capabilities())
            .contains(ModelCapability.THINKING, ModelCapability.TOOLS));
  }

  @Test
  void embedQuery_WithRealEmbeddingModel_RanksTheMatchingDocumentFirst() {
    // Arrange
    OllamaEmbeddingAdapter adapter = OllamaTestSupport.embeddingAdapter(BASE_URL,
        new OllamaProperties.Knowledge(OllamaTestProperties.EMBEDDING_MODEL, 32, "", ""));
    List<float[]> documents = adapter.embedDocuments(List.of(
        "Кошка спит на подоконнике.", "The invoice is due on Friday."));

    // Act
    float[] query = adapter.embedQuery("When must the bill be paid?");

    // Assert
    assertThat(dot(query, documents.get(1))).isGreaterThan(dot(query, documents.get(0)));
    assertThat(adapter.profile().dimensions()).isEqualTo(1024);
  }

  private static double dot(float[] left, float[] right) {
    double sum = 0;
    for (int i = 0; i < left.length; i++) {
      sum += left[i] * right[i];
    }
    return sum;
  }
}
