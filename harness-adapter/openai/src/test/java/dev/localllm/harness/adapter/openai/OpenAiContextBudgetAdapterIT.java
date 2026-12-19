package dev.localllm.harness.adapter.openai;

import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.application.model.ProviderModel;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

class OpenAiContextBudgetAdapterIT {

  @RegisterExtension
  static WireMockExtension api = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @ParameterizedTest
  @ValueSource(strings = {"context_length", "context_window", "max_input_tokens"})
  void contextLength_ReportedByTheApi_IsReadAndCached(String field) {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson("{\"object\":\"list\",\"data\":["
        + "{\"id\":\"kimi-k3\",\"object\":\"model\",\"" + field + "\":262144}]}")));
    OpenAiContextBudgetAdapter adapter = adapter(List.of());

    // Act
    int first = adapter.contextLength("kimi-k3");
    int second = adapter.contextLength("kimi-k3");

    // Assert
    assertThat(first).isEqualTo(262_144);
    assertThat(second).isEqualTo(262_144);
    api.verify(1, getRequestedFor(urlEqualTo("/v1/models")));
  }

  @Test
  void contextLength_NotReported_TakesTheConfiguredWindow() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson(
        "{\"object\":\"list\",\"data\":[{\"id\":\"gpt-6\",\"object\":\"model\"}]}")));

    // Act
    int length = adapter(List.of(new ProviderModel("gpt-6", 400_000, true)))
        .contextLength("gpt-6");

    // Assert
    assertThat(length).isEqualTo(400_000);
  }

  @Test
  void contextLength_WhenNothingTells_TakesTheFallback() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(aResponse().withStatus(404)));

    // Act
    int length = adapter(List.of(new ProviderModel("other", 1_000_000, false)))
        .contextLength("local-model");

    // Assert
    assertThat(length).isEqualTo(OpenAiTestSupport.FALLBACK_CONTEXT_LENGTH);
  }

  private static OpenAiContextBudgetAdapter adapter(List<ProviderModel> configured) {
    return new OpenAiContextBudgetAdapter(OpenAiTestSupport.client(api.baseUrl() + "/v1"),
        Mappers.getMapper(ModelInfoOpenAiMapper.class), configured,
        OpenAiTestSupport.FALLBACK_CONTEXT_LENGTH);
  }
}
