package dev.localllm.harness.infrastructure.in.rpc;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import static dev.localllm.harness.infrastructure.in.rpc.RpcTestContext.INITIALIZE;
import static dev.localllm.harness.infrastructure.in.rpc.RpcTestContext.SHUTDOWN;
import static org.assertj.core.api.Assertions.assertThat;

class RpcServerTest {

  private final RpcTestContext context = new RpcTestContext();

  @Test
  void serve_InitializeThenShutdown_ReportsStateAndStopsReading() {
    // Act
    RpcTestContext.Session session = context.serve(INITIALIZE, SHUTDOWN,
        "{\"jsonrpc\":\"2.0\",\"id\":100,\"method\":\"initialize\",\"params\":{}}");

    // Assert
    assertThat(session.exitCode()).isZero();
    assertThat(session.messages()).hasSize(2)
        .allSatisfy(message -> assertThat(message.path("jsonrpc").asString()).isEqualTo("2.0"));
    JsonNode result = session.response(1).path("result");
    assertThat(result.path("protocolVersion").asString()).isEqualTo("4.1");
    assertThat(result.path("harnessVersion").asString()).isEqualTo("0.1.0");
    assertThat(result.path("providers")).hasSize(2);
    assertThat(result.path("providers").get(0).path("provider").asString()).isEqualTo("ollama");
    assertThat(result.path("providers").get(0).path("kind").asString()).isEqualTo("ollama");
    assertThat(result.path("providers").get(0).path("active").asBoolean()).isTrue();
    assertThat(result.path("providers").get(1).path("available").asBoolean()).isFalse();
    JsonNode state = result.path("state");
    assertThat(state.path("sessionId").isNull()).isTrue();
    assertThat(state.path("provider").asString()).isEqualTo("ollama");
    assertThat(state.path("model").asString()).isEqualTo("qwen3.5:27b");
    assertThat(state.path("mode").asString()).isEqualTo("chat");
    assertThat(state.path("thinkingEnabled").asBoolean()).isTrue();
    assertThat(session.response(99).path("result").isObject()).isTrue();
    assertThat(session.response(99).path("result").isEmpty()).isTrue();
  }

  @Test
  void serve_EndOfInputWithoutShutdown_ReturnsZero() {
    // Act
    RpcTestContext.Session session = context.serve(INITIALIZE);

    // Assert
    assertThat(session.exitCode()).isZero();
    assertThat(session.messages()).hasSize(1);
  }

  @Test
  void serve_LineThatIsNotJson_AnswersParseErrorWithNullIdAndGoesOn() {
    // Act
    RpcTestContext.Session session = context.serve("not json", "", INITIALIZE, SHUTDOWN);

    // Assert
    JsonNode error = session.messages().get(0);
    assertThat(error.has("id")).isTrue();
    assertThat(error.path("id").isNull()).isTrue();
    assertThat(error.path("error").path("code").asInt()).isEqualTo(RpcProtocol.PARSE_ERROR);
    assertThat(error.path("error").has("data")).isFalse();
    assertThat(session.response(1).has("result")).isTrue();
  }

  @Test
  void serve_MethodBeforeInitialize_IsRefused() {
    // Act
    RpcTestContext.Session session = context.serve(
        "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"session.list\",\"params\":{}}", SHUTDOWN);

    // Assert
    JsonNode error = session.response(2).path("error");
    assertThat(error.path("code").asInt()).isEqualTo(RpcProtocol.NOT_INITIALIZED);
    assertThat(error.path("message").asString()).contains("initialize");
  }

  @Test
  void serve_UnknownMethodAfterInitialize_AnswersMethodNotFound() {
    // Act
    RpcTestContext.Session session = context.serve(INITIALIZE,
        "{\"jsonrpc\":\"2.0\",\"id\":\"abc\",\"method\":\"nope\"}", SHUTDOWN);

    // Assert
    JsonNode response = session.messages().stream()
        .filter(message -> "abc".equals(message.path("id").asString(null)))
        .findFirst().orElseThrow();
    assertThat(response.path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.METHOD_NOT_FOUND);
    assertThat(response.path("error").path("message").asString()).contains("nope");
  }

  @Test
  void serve_OtherMajorProtocolVersion_IsRefusedAndStaysUninitialized() {
    // Act
    RpcTestContext.Session session = context.serve(
        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
            + "\"params\":{\"protocolVersion\":\"2.1\"}}",
        "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"context.usage\"}", SHUTDOWN);

    // Assert
    assertThat(session.response(1).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.UNSUPPORTED_VERSION);
    assertThat(session.response(2).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.NOT_INITIALIZED);
    assertThat(context.connection.isInitialized()).isFalse();
  }

  @Test
  void serve_InitializeWithoutVersion_AnswersInvalidParams() {
    // Act
    RpcTestContext.Session session = context.serve(
        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}", SHUTDOWN);

    // Assert
    assertThat(session.response(1).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_PARAMS);
  }

  @Test
  void serve_MalformedRequests_AnswerInvalidRequestOrParams() {
    // Act
    RpcTestContext.Session session = context.serve(
        "[" + INITIALIZE + "]",
        "{\"jsonrpc\":\"2.1\",\"id\":3,\"method\":\"initialize\"}",
        "{\"jsonrpc\":\"2.0\",\"id\":4}",
        "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"initialize\",\"params\":[\"1\"]}",
        "{\"jsonrpc\":\"2.0\",\"id\":{\"a\":1},\"method\":\"initialize\"}",
        SHUTDOWN);

    // Assert
    assertThat(session.messages().get(0).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_REQUEST);
    assertThat(session.response(3).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_REQUEST);
    assertThat(session.response(4).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_REQUEST);
    assertThat(session.response(5).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_PARAMS);
    assertThat(session.messages().get(4).path("id").isNull()).isTrue();
    assertThat(session.messages().get(4).path("error").path("code").asInt())
        .isEqualTo(RpcProtocol.INVALID_REQUEST);
  }

  @Test
  void serve_NotificationWithoutId_GetsNoResponse() {
    // Act
    RpcTestContext.Session session = context.serve(
        "{\"jsonrpc\":\"2.0\",\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"4\"}}",
        SHUTDOWN);

    // Assert
    assertThat(session.messages()).hasSize(1);
    assertThat(session.response(99).has("result")).isTrue();
    assertThat(context.connection.isInitialized()).isTrue();
  }

  @Test
  void serve_Initialize_SendsKnownMcpStatesAfterItsResponse() {
    // Arrange
    context.mcpReporter.connecting("fs");
    context.mcpReporter.connected("fs", 3);
    context.mcpReporter.problem("mcp.json: нет объекта mcpServers");

    // Act
    RpcTestContext.Session session = context.serve(INITIALIZE, SHUTDOWN);

    // Assert
    assertThat(session.messages()).extracting(message -> message.path("method").asString(""))
        .containsExactly("", "mcp.status", "log", "");
    JsonNode status = session.messages().get(1).path("params");
    assertThat(status.path("server").asString()).isEqualTo("fs");
    assertThat(status.path("state").asString()).isEqualTo("connected");
    assertThat(status.path("tools").asInt()).isEqualTo(3);
    assertThat(session.messages().get(2).path("params").path("level").asString())
        .isEqualTo("warn");
  }
}
