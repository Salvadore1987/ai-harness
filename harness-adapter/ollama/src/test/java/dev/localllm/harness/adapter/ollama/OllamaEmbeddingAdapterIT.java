package dev.localllm.harness.adapter.ollama;

import java.util.List;
import java.util.concurrent.CancellationException;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.exception.EmbeddingModelNotFoundException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.model.EmbeddingProfile;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class OllamaEmbeddingAdapterIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final String MODEL = "qwen3-embedding:0.6b";

  @Test
  void embedDocuments_MoreThanABatch_SendsBatchesWithPrefixAndKeepsOrder() {
    // Arrange
    stubEmbed("[\"doc: a\",\"doc: b\"]", "[[3,4],[0,2]]");
    stubEmbed("[\"doc: c\"]", "[[1,0]]");
    OllamaEmbeddingAdapter adapter = adapter(2, "doc: ", "");

    // Act
    List<float[]> vectors = adapter.embedDocuments(List.of("a", "b", "c"));

    // Assert
    assertThat(vectors).containsExactly(
        new float[] {0.6f, 0.8f}, new float[] {0, 1}, new float[] {1, 0});
    ollama.verify(exactly(2), postRequestedFor(urlEqualTo("/api/embed")));
  }

  @Test
  void embedQuery_WithInstruction_PutsItBeforeTheQueryAndNormalizes() {
    // Arrange
    stubEmbed("[\"query: q\"]", "[[2,2,1]]");
    OllamaEmbeddingAdapter adapter = adapter(32, "", "query: ");

    // Act
    float[] vector = adapter.embedQuery("q");

    // Assert
    assertThat(vector[0]).isCloseTo(2f / 3, within(1e-6f));
    assertThat(vector[2]).isCloseTo(1f / 3, within(1e-6f));
  }

  @Test
  void profile_BeforeAnyEmbedding_LearnsDimensionsFromTheModel() {
    // Arrange
    ollama.stubFor(post("/api/embed").willReturn(okJson(response("[[1,0,0,0]]"))));
    OllamaEmbeddingAdapter adapter = adapter(32, "doc: ", "query: ");

    // Act
    EmbeddingProfile profile = adapter.profile();

    // Assert
    assertThat(profile).isEqualTo(new EmbeddingProfile("ollama", MODEL, 4, "doc: ", "query: "));
  }

  @Test
  void embedQuery_WhenModelMissing_ThrowsEmbeddingModelNotFoundWithPullHint() {
    // Arrange
    ollama.stubFor(post("/api/embed").willReturn(aResponse()
        .withStatus(404)
        .withHeader("Content-Type", "application/json")
        .withBody("{\"error\":\"model \\\"" + MODEL + "\\\" not found, try pulling it first\"}")));
    OllamaEmbeddingAdapter adapter = adapter(32, "", "");

    // Act & Assert
    assertThatThrownBy(() -> adapter.embedQuery("q"))
        .isInstanceOf(EmbeddingModelNotFoundException.class)
        .hasMessageContaining("ollama pull " + MODEL);
  }

  @Test
  void embedQuery_WhenServerDown_ThrowsLlmUnavailable() {
    // Arrange
    OllamaEmbeddingAdapter adapter = OllamaTestSupport.embeddingAdapter("http://localhost:1",
        new OllamaProperties.Knowledge(MODEL, 32, "", ""));

    // Act & Assert
    assertThatThrownBy(() -> adapter.embedQuery("q"))
        .isInstanceOf(LlmUnavailableException.class);
  }

  @Test
  void embedDocuments_OnInterruptedThread_StopsBeforeTheNextBatch() {
    // Arrange
    OllamaEmbeddingAdapter adapter = adapter(2, "", "");
    Thread.currentThread().interrupt();

    // Act & Assert
    try {
      assertThatThrownBy(() -> adapter.embedDocuments(List.of("a", "b", "c")))
          .isInstanceOf(CancellationException.class);
      ollama.verify(exactly(0), postRequestedFor(urlEqualTo("/api/embed")));
    } finally {
      Thread.interrupted();
    }
  }

  private static OllamaEmbeddingAdapter adapter(
      int batchSize, String documentPrefix, String queryInstruction) {
    return OllamaTestSupport.embeddingAdapter(ollama.baseUrl(),
        new OllamaProperties.Knowledge(MODEL, batchSize, documentPrefix, queryInstruction));
  }

  private static void stubEmbed(String input, String embeddings) {
    ollama.stubFor(post("/api/embed")
        .withRequestBody(equalToJson("{\"model\":\"" + MODEL + "\",\"input\":" + input + "}",
            true, true))
        .willReturn(okJson(response(embeddings))));
  }

  private static String response(String embeddings) {
    return "{\"model\":\"" + MODEL + "\",\"embeddings\":" + embeddings + "}";
  }
}
