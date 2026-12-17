package dev.localllm.harness.infrastructure.in.rpc;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import org.mapstruct.factory.Mappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.service.ListProvidersQueryService;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.config.RpcConfig;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcAgentErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcErrorReporter;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcFallbackErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcLlmErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcModelErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcProtocolErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcProviderErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcSessionErrorHandler;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.rpc.method.InitializeMethod;
import dev.localllm.harness.infrastructure.in.rpc.method.ShutdownMethod;

/**
 * RPC adapter wired to the real application services over in-memory port fakes.
 */
final class RpcTestContext {

  static final String INITIALIZE =
      "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
          + "\"params\":{\"protocolVersion\":\"1\",\"client\":\"test\"}}";
  static final String SHUTDOWN = "{\"jsonrpc\":\"2.0\",\"id\":99,\"method\":\"shutdown\"}";

  final JsonMapper jsonMapper = new RpcConfig().rpcJsonMapper();
  final HarnessProperties properties = TestProperties.create(Path.of("build/harness-home"), false);
  final RpcConnection connection = new RpcConnection(properties);
  final RpcMapper mapper = Mappers.getMapper(RpcMapper.class);
  final RpcEnvelopeMapper envelopes = Mappers.getMapper(RpcEnvelopeMapper.class);
  final RpcErrorReporter errorReporter = new RpcErrorReporter(
      List.of(new RpcProtocolErrorHandler(), new RpcLlmErrorHandler(), new RpcModelErrorHandler(),
          new RpcSessionErrorHandler(), new RpcAgentErrorHandler(), new RpcProviderErrorHandler(),
          new RpcFallbackErrorHandler()),
      envelopes);
  final FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
      FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE);

  RpcDispatcher dispatcher() {
    InitializeMethod initialize = new InitializeMethod(
        new ListProvidersQueryService(providers, Mappers.getMapper(TurnApplicationMapper.class)),
        connection, mapper, properties);
    return new RpcDispatcher(List.of(initialize, new ShutdownMethod()), connection,
        errorReporter, envelopes, jsonMapper);
  }

  RpcServer server() {
    return new RpcServer(dispatcher(), new NdjsonWriter(jsonMapper));
  }

  /**
   * Feeds the lines to a server and collects what it wrote.
   *
   * @param lines requests, one per line
   * @return exit code and every written line parsed as JSON
   */
  Session serve(String... lines) {
    String input = String.join("\n", lines) + "\n";
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    int exitCode = server().serve(
        new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
    List<JsonNode> messages = output.toString(StandardCharsets.UTF_8).lines()
        .map(jsonMapper::readTree)
        .toList();
    return new Session(exitCode, messages);
  }

  /**
   * Outcome of one served session.
   *
   * @param exitCode value returned by the server
   * @param messages written messages in order
   */
  record Session(int exitCode, List<JsonNode> messages) {

    JsonNode response(int id) {
      return messages.stream()
          .filter(message -> message.path("id").asInt(-1) == id)
          .findFirst()
          .orElseThrow(() -> new AssertionError("No response with id " + id + ": " + messages));
    }
  }
}
