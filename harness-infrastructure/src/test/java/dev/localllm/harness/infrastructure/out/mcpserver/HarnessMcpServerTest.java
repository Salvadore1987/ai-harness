package dev.localllm.harness.infrastructure.out.mcpserver;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.ToolServer;
import dev.localllm.harness.infrastructure.out.mcpserver.mapper.HarnessMcpMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HarnessMcpServerTest {

  private static final String READ_SCHEMA = """
      {"type":"object","properties":{"path":{"type":"string"}},"required":["path"]}""";
  private static final List<ToolSpec> TOOLS = List.of(
      new ToolSpec("read_file", "Reads a file", READ_SCHEMA, ToolSource.BUILTIN, null),
      new ToolSpec("run_shell", "Runs a command",
          "{\"type\":\"object\",\"properties\":{\"command\":{\"type\":\"string\"}}}",
          ToolSource.BUILTIN, null));
  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
  private final RecordingGateway gateway = new RecordingGateway();
  private ToolServer server;
  private McpSyncClient client;

  @BeforeEach
  void setUp() {
    server = new HarnessMcpServerFactory(Mappers.getMapper(HarnessMcpMapper.class)).start(TOOLS);
    client = client(server);
  }

  private static McpSyncClient client(ToolServer server) {
    return McpClient.sync(HttpClientStreamableHttpTransport
            .builder("http://127.0.0.1:" + server.endpoint().getPort())
            .endpoint(server.endpoint().getPath())
            .addHttpRequestCustomizer((request, method, uri, body, context) ->
                request.header("Authorization", "Bearer " + server.bearerToken()))
            .build())
        .requestTimeout(TIMEOUT)
        .build();
  }

  @AfterEach
  void tearDown() {
    client.close();
    server.close();
  }

  @Test
  void start_Always_ListensOnLoopbackWithAStrongToken() {
    // Arrange
    // Act
    URI endpoint = server.endpoint();

    // Assert
    assertThat(endpoint.getHost()).isEqualTo("127.0.0.1");
    assertThat(endpoint.getPort()).isPositive();
    assertThat(endpoint.getPath()).isEqualTo("/mcp");
    assertThat(server.bearerToken()).hasSizeGreaterThanOrEqualTo(43);
    assertThat(server.toString()).doesNotContain(server.bearerToken());
  }

  @Test
  void listTools_Always_ReturnsTheToolsWithTheirSchemas() {
    // Arrange
    client.initialize();

    // Act
    List<McpSchema.Tool> tools = client.listTools().tools();

    // Assert
    assertThat(tools).extracting(McpSchema.Tool::name).containsExactly("read_file", "run_shell");
    assertThat(tools.getFirst().description()).isEqualTo("Reads a file");
    assertThat(tools.getFirst().inputSchema())
        .containsEntry("type", "object")
        .containsEntry("required", List.of("path"));
  }

  @Test
  void listTools_OnlyTheAgentTool_IsMarkedReadOnly() {
    // Arrange
    HarnessMcpMapper mapper = Mappers.getMapper(HarnessMcpMapper.class);

    // Act & Assert
    assertThat(mapper.toAnnotations(tool("agent_run", ToolSource.BUILTIN)))
        .isNotNull().extracting(McpSchema.ToolAnnotations::readOnlyHint).isEqualTo(true);
    assertThat(mapper.toAnnotations(tool("agent_run", ToolSource.MCP))).isNull();
    assertThat(mapper.toAnnotations(tool("read_file", ToolSource.BUILTIN))).isNull();
    try (ToolServer agents = new HarnessMcpServerFactory(mapper)
        .start(List.of(tool("agent_run", ToolSource.BUILTIN)));
        McpSyncClient agentClient = client(agents)) {
      agentClient.initialize();
      assertThat(agentClient.listTools().tools().getFirst().annotations().readOnlyHint())
          .isTrue();
    }
  }

  private static ToolSpec tool(String name, ToolSource source) {
    return new ToolSpec(name, name, "{\"type\":\"object\"}", source, null);
  }

  @Test
  void callTool_BoundTurn_GoesToTheGatewayWithTheEngineCallId() {
    // Arrange
    server.bind(gateway);
    client.initialize();

    // Act
    McpSchema.CallToolResult result = client.callTool(McpSchema.CallToolRequest
        .builder("read_file")
        .arguments(Map.of("path", "README.md"))
        .meta(Map.of(HarnessMcpMapper.TOOL_USE_ID, "toolu_01"))
        .build());

    // Assert
    assertThat(gateway.calls).containsExactly(
        new ToolCall("toolu_01", "read_file", "{\"path\":\"README.md\"}"));
    assertThat(result.isError()).isFalse();
    assertThat(text(result)).isEqualTo("read_file done");
  }

  @Test
  void callTool_ToolFails_ReturnsAnErrorResult() {
    // Arrange
    gateway.fail = true;
    server.bind(gateway);
    client.initialize();

    // Act
    McpSchema.CallToolResult result = client.callTool(McpSchema.CallToolRequest
        .builder("run_shell").arguments(Map.of("command", "false")).build());

    // Assert
    assertThat(result.isError()).isTrue();
    assertThat(text(result)).isEqualTo("exit code 1");
  }

  @Test
  void callTool_NoTurnBound_IsRejectedWithoutExecution() {
    // Arrange
    client.initialize();

    // Act
    McpSchema.CallToolResult result = client.callTool(McpSchema.CallToolRequest
        .builder("read_file").arguments(Map.of("path", "a")).build());

    // Assert
    assertThat(result.isError()).isTrue();
    assertThat(text(result)).contains("No turn");
    assertThat(gateway.calls).isEmpty();
  }

  @Test
  void cancelledNotification_DuringCall_InterruptsTheCall() throws Exception {
    // Arrange
    gateway.block = true;
    server.bind(gateway);
    CompletableFuture<HttpResponse<String>> call = http.sendAsync(post("""
        {"jsonrpc":"2.0","id":7,"method":"tools/call",
         "params":{"name":"run_shell","arguments":{"command":"sleep 60"}}}"""),
        HttpResponse.BodyHandlers.ofString());
    assertThat(gateway.started.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

    // Act
    HttpResponse<String> cancel = http.send(post("""
        {"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":7}}"""),
        HttpResponse.BodyHandlers.ofString());

    // Assert
    assertThat(cancel.statusCode()).isEqualTo(202);
    assertThat(gateway.interrupted.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
    assertThat(call.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(200);
  }

  @Test
  void unbind_DuringCall_InterruptsTheCall() throws Exception {
    // Arrange
    gateway.block = true;
    server.bind(gateway);
    CompletableFuture<HttpResponse<String>> call = http.sendAsync(post("""
        {"jsonrpc":"2.0","id":"c1","method":"tools/call",
         "params":{"name":"run_shell","arguments":{"command":"sleep 60"}}}"""),
        HttpResponse.BodyHandlers.ofString());
    assertThat(gateway.started.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();

    // Act
    server.unbind();

    // Assert
    assertThat(gateway.interrupted.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
    assertThat(call.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS).statusCode()).isEqualTo(200);
  }

  @Test
  void request_WrongToken_IsRejectedWith401() throws Exception {
    // Arrange
    HttpRequest request = HttpRequest.newBuilder(server.endpoint())
        .header("Authorization", "Bearer wrong")
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(toolsList()))
        .build();

    // Act
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

    // Assert
    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.body()).isEmpty();
  }

  @Test
  void request_WithoutToken_IsRejectedWith401() throws Exception {
    // Arrange
    HttpRequest request = HttpRequest.newBuilder(server.endpoint())
        .POST(HttpRequest.BodyPublishers.ofString(toolsList()))
        .build();

    // Act
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

    // Assert
    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Test
  void request_WithOrigin_IsRejectedWith403() throws Exception {
    // Arrange
    HttpRequest request = authorized()
        .header("Origin", "http://evil.example")
        .POST(HttpRequest.BodyPublishers.ofString(toolsList()))
        .build();

    // Act
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

    // Assert
    assertThat(response.statusCode()).isEqualTo(403);
  }

  @Test
  void request_ForeignHost_IsRejectedWith403() throws Exception {
    // Arrange
    String body = toolsList();
    String request = "POST /mcp HTTP/1.1\r\n"
        + "Host: evil.example:" + server.endpoint().getPort() + "\r\n"
        + "Authorization: Bearer " + server.bearerToken() + "\r\n"
        + "Content-Type: application/json\r\n"
        + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n"
        + "Connection: close\r\n\r\n" + body;

    // Act
    String statusLine = rawRequest(request);

    // Assert
    assertThat(statusLine).startsWith("HTTP/1.1 403");
  }

  @Test
  void get_SseStream_IsNotOffered() throws Exception {
    // Arrange
    HttpRequest request = authorized().header("Accept", "text/event-stream").GET().build();

    // Act
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

    // Assert
    assertThat(response.statusCode()).isEqualTo(405);
  }

  @Test
  void close_Always_ReleasesThePort() {
    // Arrange
    int port = server.endpoint().getPort();

    // Act
    server.close();

    // Assert
    assertThatThrownBy(() -> new Socket("127.0.0.1", port).close())
        .isInstanceOf(ConnectException.class);
  }

  private HttpRequest.Builder authorized() {
    return HttpRequest.newBuilder(server.endpoint())
        .timeout(TIMEOUT)
        .header("Authorization", "Bearer " + server.bearerToken())
        .header("Content-Type", "application/json")
        .header("Accept", "application/json, text/event-stream");
  }

  private HttpRequest post(String body) {
    return authorized().POST(HttpRequest.BodyPublishers.ofString(body)).build();
  }

  private String rawRequest(String request) throws IOException {
    try (Socket socket = new Socket("127.0.0.1", server.endpoint().getPort())) {
      socket.setSoTimeout((int) TIMEOUT.toMillis());
      OutputStream out = socket.getOutputStream();
      out.write(request.getBytes(StandardCharsets.UTF_8));
      out.flush();
      InputStream in = socket.getInputStream();
      String response = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      return response.lines().findFirst().orElse("");
    }
  }

  private static String toolsList() {
    return "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}";
  }

  private static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().getFirst()).text();
  }

  /** Gateway that records the calls and can block a call until it is interrupted. */
  private static final class RecordingGateway implements ToolGateway {

    private final List<ToolCall> calls = new CopyOnWriteArrayList<>();
    private final CountDownLatch started = new CountDownLatch(1);
    private final CountDownLatch interrupted = new CountDownLatch(1);
    private volatile boolean fail;
    private volatile boolean block;

    @Override
    public List<ToolSpec> tools() {
      return TOOLS;
    }

    @Override
    public ToolResult call(ToolCall call) {
      calls.add(call);
      if (block) {
        started.countDown();
        try {
          Thread.sleep(Duration.ofMinutes(1));
        } catch (InterruptedException e) {
          interrupted.countDown();
          Thread.currentThread().interrupt();
          return ToolResult.rejected(call, "interrupted");
        }
      }
      if (fail) {
        return new ToolResult(call.id(), call.name(), "exit code 1", true, false, Duration.ZERO);
      }
      return new ToolResult(call.id(), call.name(), call.name() + " done", false, false,
          Duration.ZERO);
    }
  }
}
