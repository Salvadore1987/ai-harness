package dev.localllm.harness.adapter.openai;

import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException.Reason;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderModel;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiModelCatalogAdapterIT {

  @RegisterExtension
  static WireMockExtension api = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final String MODELS = "{\"object\":\"list\",\"data\":["
      + "{\"id\":\"grok-5\",\"object\":\"model\",\"created\":1,\"owned_by\":\"xai\"},"
      + "{\"id\":\"grok-5-mini\",\"object\":\"model\",\"created\":1,\"owned_by\":\"xai\"}]}";

  private static final List<ProviderModel> CONFIGURED = List.of(
      new ProviderModel("grok-5", 256_000, true), new ProviderModel("grok-code", null, false));

  @Test
  void listModels_FromTheApi_MarksConfiguredReasoningModelsAsThinking() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson(MODELS)));

    // Act
    List<ModelInfo> models = adapter(api.baseUrl() + "/v1").listModels();

    // Assert
    assertThat(models).extracting(ModelInfo::name).containsExactly("grok-5", "grok-5-mini");
    assertThat(models.get(0).capabilities())
        .containsExactlyInAnyOrder(ModelCapability.TOOLS, ModelCapability.THINKING);
    assertThat(models.get(1).capabilities()).containsExactly(ModelCapability.TOOLS);
    assertThat(models.get(0).parameterSize()).isEqualTo("-");
  }

  @Test
  void listModels_WhenTheApiHasNoList_ReturnsTheConfiguredModelsAndTheDefault() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(aResponse().withStatus(404)));

    // Act
    List<ModelInfo> models = adapter(api.baseUrl() + "/v1").listModels();

    // Assert
    assertThat(models).extracting(ModelInfo::name).containsExactly("grok-5", "grok-code");
  }

  @Test
  void listModels_WhenKeyIsRejected_ThrowsProviderUnavailable() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(aResponse().withStatus(401)
        .withHeader("Content-Type", "application/json")
        .withBody("{\"error\":{\"message\":\"bad key\",\"code\":\"invalid_api_key\"}}")));

    // Act & Assert
    assertThatThrownBy(() -> adapter(api.baseUrl() + "/v1").listModels())
        .isInstanceOfSatisfying(ProviderUnavailableException.class,
            error -> assertThat(error.getReason()).isEqualTo(Reason.CREDENTIALS_REJECTED));
  }

  @Test
  void listModels_WhenTheApiIsUnreachable_ThrowsLlmUnavailable() {
    // Act & Assert
    assertThatThrownBy(() -> adapter("http://localhost:1/v1").listModels())
        .isInstanceOf(LlmUnavailableException.class);
  }

  @Test
  void findModel_ConfiguredButNotListed_FindsIt() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson(MODELS)));
    OpenAiModelCatalogAdapter adapter = adapter(api.baseUrl() + "/v1");

    // Act & Assert
    assertThat(adapter.findModel("grok-code")).map(ModelInfo::name).contains("grok-code");
    assertThat(adapter.findModel("grok-5-mini")).isPresent();
    assertThat(adapter.findModel("gpt-nope")).isEmpty();
  }

  private static OpenAiModelCatalogAdapter adapter(String baseUrl) {
    return new OpenAiModelCatalogAdapter(OpenAiTestSupport.client(baseUrl), CONFIGURED,
        OpenAiTestSupport.MODEL, Mappers.getMapper(ModelInfoOpenAiMapper.class),
        OpenAiTestSupport.translator(baseUrl));
  }
}
