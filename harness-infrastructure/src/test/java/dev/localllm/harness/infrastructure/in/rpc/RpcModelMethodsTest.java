package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;

import static org.assertj.core.api.Assertions.assertThat;

class RpcModelMethodsTest {

  @TempDir
  Path project;

  private final RpcTestContext context = new RpcTestContext().initialized();

  @Test
  void providerList_AfterInitialize_MarksStartingProviderActive() {
    // Act
    JsonNode providers = context.result("provider.list", null).path("providers");

    // Assert
    assertThat(providers).hasSize(2);
    assertThat(providers.get(0).path("provider").asString()).isEqualTo("ollama");
    assertThat(providers.get(0).path("active").asBoolean()).isTrue();
    assertThat(providers.get(1).path("available").asBoolean()).isFalse();
  }

  @Test
  void providerSwitch_ToAvailableProvider_StartsNewSessionWithItsDefaultModel() {
    // Arrange
    RpcTestContext anthropic = new RpcTestContext(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC).initialized();
    String before = anthropic.result("session.start", "{\"cwd\":" + anthropic.json(project) + "}")
        .path("sessionId").asString();

    // Act
    JsonNode state = anthropic.result("provider.switch", "{\"provider\":\"anthropic\"}");

    // Assert
    assertThat(state.path("provider").asString()).isEqualTo("anthropic");
    assertThat(state.path("model").asString()).isEqualTo("claude-opus-5-5");
    assertThat(state.path("sessionId").asString()).isNotEqualTo(before);
    assertThat(state.path("cwd").asString()).isEqualTo(project.toString());
    assertThat(anthropic.result("model.running", null).path("models")).isEmpty();
  }

  @Test
  void providerSwitch_ToActiveProvider_KeepsSession() {
    // Arrange
    String before = start().path("sessionId").asString();

    // Act
    JsonNode state = context.result("provider.switch", "{\"provider\":\"ollama\"}");

    // Assert
    assertThat(state.path("sessionId").asString()).isEqualTo(before);
  }

  @Test
  void providerSwitch_ToUnavailableProvider_AnswersProviderUnavailableAndKeepsState() {
    // Arrange
    String before = start().path("sessionId").asString();

    // Act
    JsonNode error = context.error("provider.switch", "{\"provider\":\"anthropic\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(500_003);
    JsonNode providers = context.result("provider.list", null).path("providers");
    assertThat(providers.get(0).path("active").asBoolean()).isTrue();
    assertThat(context.result("mode.set", "{\"mode\":\"plan\"}").path("sessionId").asString())
        .isEqualTo(before);
  }

  @Test
  void providerSwitch_UnknownProvider_AnswersProviderUnavailable() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("provider.switch", "{\"provider\":\"openai\"}");

    // Assert
    assertThat(error.path("data").path("harnessCode").asString())
        .isEqualTo(ProviderUnavailableException.CODE);
    assertThat(error.path("message").asString())
        .isEqualTo("Провайдер openai недоступен: такой провайдер не настроен");
  }

  @Test
  void providerSwitch_MalformedId_AnswersInvalidParams() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("provider.switch", "{\"provider\":\"no such\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(error.path("message").asString()).contains("no such");
  }

  @Test
  void modelList_WithPrefix_ReturnsMatchingModelsWithCapabilitiesAndPid() {
    // Act
    JsonNode models = context.result("model.list", "{\"prefix\":\"qwen\"}").path("models");

    // Assert
    assertThat(models).hasSize(1);
    JsonNode qwen = models.get(0);
    assertThat(qwen.path("name").asString()).isEqualTo("qwen3.5:27b");
    assertThat(qwen.path("parameterSize").asString()).isEqualTo("27B");
    assertThat(qwen.path("thinkingSupported").asBoolean()).isTrue();
    assertThat(qwen.path("toolsSupported").asBoolean()).isTrue();
    assertThat(qwen.path("pid").asLong()).isEqualTo(63_490L);
  }

  @Test
  void modelList_WithProvider_ListsModelsOfThatProvider() {
    // Act
    JsonNode models = context.result("model.list", "{\"provider\":\"ollama\"}").path("models");

    // Assert
    assertThat(models).isNotEmpty();
  }

  @Test
  void modelList_UnknownProvider_AnswersInvalidParams() {
    // Act
    JsonNode error = context.error("model.list", "{\"provider\":\"no such\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void modelSwitch_ToModelWithoutCapabilities_TurnsThinkingOffAndAgentBackToChat() {
    // Arrange
    context.result("session.start",
        "{\"cwd\":" + context.json(project) + ",\"mode\":\"agent\"}");

    // Act
    JsonNode state = context.result("model.switch", "{\"model\":\"codellama:7b-instruct\"}");

    // Assert
    assertThat(state.path("model").asString()).isEqualTo("codellama:7b-instruct");
    assertThat(state.path("thinkingEnabled").asBoolean()).isFalse();
    assertThat(state.path("thinkingSupported").asBoolean()).isFalse();
    assertThat(state.path("mode").asString()).isEqualTo("chat");
  }

  @Test
  void modelSwitch_UnknownModel_AnswersModelNotFoundAndKeepsModel() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("model.switch", "{\"model\":\"llama9:1t\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_001);
    assertThat(context.result("mode.set", "{\"mode\":\"agent\"}").path("model").asString())
        .isEqualTo("qwen3.5:27b");
  }

  @Test
  void modelRunning_Ollama_ReturnsLoadedModelsWithIsoExpiry() {
    // Act
    JsonNode models = context.result("model.running", "{}").path("models");

    // Assert
    assertThat(models).hasSize(1);
    assertThat(models.get(0).path("name").asString()).isEqualTo("qwen3.5:27b");
    assertThat(models.get(0).path("contextLength").asInt()).isEqualTo(32_768);
    assertThat(models.get(0).path("expiresAt").asString()).isEqualTo("2026-10-29T16:32:51Z");
    assertThat(models.get(0).path("pid").asLong()).isEqualTo(63_490L);
  }

  @Test
  void modelStop_LoadedModelByPid_ReturnsItsNameAndPid() {
    // Act
    JsonNode stopped = context.result("model.stop", "{\"target\":\"63490\"}");

    // Assert
    assertThat(stopped.path("name").asString()).isEqualTo("qwen3.5:27b");
    assertThat(stopped.path("pid").asLong()).isEqualTo(63_490L);
  }

  @Test
  void modelStop_WithoutTargetOrUnknownTarget_AnswersInvalidParamsOrNotRunning() {
    // Act
    JsonNode missing = context.error("model.stop", "{}");
    JsonNode unknown = context.error("model.stop", "{\"target\":\"gemma3\"}");

    // Assert
    assertThat(missing.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(unknown.path("code").asInt()).isEqualTo(300_005);
  }

  @Test
  void thinkingToggle_Off_ReturnsAppliedFlag() {
    // Arrange
    start();

    // Act
    JsonNode result = context.result("thinking.toggle", "{\"enabled\":false}");

    // Assert
    assertThat(result.path("enabled").asBoolean()).isFalse();
    assertThat(context.result("mode.set", "{\"mode\":\"plan\"}")
        .path("thinkingEnabled").asBoolean()).isFalse();
  }

  @Test
  void thinkingToggle_OnForModelThatCannotThink_AnswersThinkingNotSupported() {
    // Arrange
    context.result("session.start",
        "{\"cwd\":" + context.json(project) + ",\"model\":\"codellama:7b-instruct\"}");

    // Act
    JsonNode error = context.error("thinking.toggle", "{\"enabled\":true}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(300_002);
  }

  @Test
  void thinkingToggle_WithoutFlag_AnswersInvalidParams() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("thinking.toggle", "{}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(error.path("message").asString()).contains("enabled");
  }

  @Test
  void modeSet_AgentSynonym_ReturnsStateInAutoMode() {
    // Arrange
    start();

    // Act
    JsonNode state = context.result("mode.set", "{\"mode\":\"AGENT\"}");

    // Assert
    assertThat(state.path("mode").asString()).isEqualTo("auto");
  }

  @Test
  void modeSet_ChatInProject_IsRefusedWithAdvice() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("mode.set", "{\"mode\":\"chat\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(error.path("message").asString()).contains("plan", "manual");
  }

  @Test
  void modeSet_UnknownMode_AnswersInvalidParams() {
    // Arrange
    start();

    // Act
    JsonNode error = context.error("mode.set", "{\"mode\":\"yolo\"}");

    // Assert
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(error.path("message").asString()).contains("chat, plan, manual, accept-edits, auto");
  }

  @Test
  void toolsList_WithMcpPrefix_ReturnsMcpToolWithServer() {
    // Act
    JsonNode tools = context.result("tools.list", "{\"prefix\":\"mcp__\"}").path("tools");

    // Assert
    assertThat(tools).hasSize(1);
    assertThat(tools.get(0).path("name").asString()).isEqualTo("mcp__fs__list_directory");
    assertThat(tools.get(0).path("source").asString()).isEqualTo("mcp");
    assertThat(tools.get(0).path("server").asString()).isEqualTo("fs");
  }

  @Test
  void toolsList_WithoutPrefix_ReturnsBuiltinToolsWithNullServer() {
    // Act
    JsonNode tools = context.result("tools.list", null).path("tools");

    // Assert
    assertThat(tools).hasSize(4);
    JsonNode builtin = tools.get(0);
    assertThat(builtin.path("source").asString()).isEqualTo("builtin");
    assertThat(builtin.has("server")).isTrue();
    assertThat(builtin.path("server").isNull()).isTrue();
  }

  private JsonNode start() {
    return context.result("session.start", "{\"cwd\":" + context.json(project) + "}");
  }
}
