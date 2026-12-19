package dev.localllm.harness.infrastructure.out.mcpserver;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.net.httpserver.HttpServer;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.schema.jackson3.DefaultJsonSchemaValidator;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.spec.McpSchema;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.ToolServer;
import dev.localllm.harness.infrastructure.out.mcpserver.mapper.HarnessMcpMapper;

/**
 * MCP server {@code harness} of one engine process: a stateless MCP Java SDK server on
 * {@code 127.0.0.1} with a random port and a random 256-bit bearer token.
 *
 * <p>Requests run on virtual threads, one per request, and the tool calls run on the thread of
 * their request, so that cancelling a request interrupts its call.
 */
final class HarnessMcpServer implements ToolServer {

  /** Name the engine sees the server under; its tools become {@code mcp__harness__<name>}. */
  static final String NAME = "harness";

  private static final Logger log = LoggerFactory.getLogger(HarnessMcpServer.class);

  private static final String PATH = "/mcp";
  private static final String VERSION = "1.0.0";
  private static final int TOKEN_BYTES = 32;
  private static final String NO_TURN = "No turn of the harness is running";
  private static final SecureRandom RANDOM = new SecureRandom();

  private final HarnessMcpMapper mapper;
  private final McpJsonMapper json;
  private final String token;
  private final LoopbackMcpTransport transport;
  private final ExecutorService executor;
  private final AtomicReference<@Nullable ToolGateway> gateway = new AtomicReference<>();
  private final McpStatelessSyncServer server;
  private final HttpServer http;
  private final URI endpoint;

  private HarnessMcpServer(List<ToolSpec> tools, HarnessMcpMapper mapper, McpJsonMapper json)
      throws IOException {
    this.mapper = mapper;
    this.json = json;
    this.token = newToken();
    this.transport = new LoopbackMcpTransport(json, token);
    this.server = McpServer.sync(transport)
        .serverInfo(NAME, VERSION)
        .jsonMapper(json)
        .jsonSchemaValidator(new DefaultJsonSchemaValidator())
        .immediateExecution(true)
        .strictToolNameValidation(false)
        .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
        .tools(mapper.toTools(tools, json).stream().map(this::specification).toList())
        .build();
    this.executor = Executors.newVirtualThreadPerTaskExecutor();
    this.http = HttpServer.create(
        new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), 0), 0);
    http.createContext(PATH, transport);
    http.setExecutor(executor);
    InetSocketAddress address = http.getAddress();
    transport.listenOn(address);
    this.endpoint = URI.create(
        "http://" + address.getAddress().getHostAddress() + ":" + address.getPort() + PATH);
    http.start();
    log.debug("MCP server {} listens on {} with {} tools", NAME, endpoint, tools.size());
  }

  /**
   * Starts a server.
   *
   * @param tools tools the server lists
   * @param mapper converts tools, calls and results
   * @param json JSON of the protocol
   * @return the running server
   * @throws UncheckedIOException if the port cannot be opened
   */
  static HarnessMcpServer start(List<ToolSpec> tools, HarnessMcpMapper mapper,
      McpJsonMapper json) {
    try {
      return new HarnessMcpServer(tools, mapper, json);
    } catch (IOException e) {
      throw new UncheckedIOException("MCP server of the harness cannot be started", e);
    }
  }

  @Override
  public URI endpoint() {
    return endpoint;
  }

  @Override
  public String bearerToken() {
    return token;
  }

  @Override
  public void bind(ToolGateway turnGateway) {
    gateway.set(turnGateway);
  }

  @Override
  public void unbind() {
    gateway.set(null);
    transport.interruptAll();
  }

  @Override
  public void close() {
    unbind();
    server.close();
    http.stop(0);
    executor.shutdownNow();
    log.debug("MCP server {} on {} stopped", NAME, endpoint);
  }

  @Override
  public String toString() {
    // The token stays out of logs and messages.
    return "HarnessMcpServer[" + endpoint + "]";
  }

  private McpStatelessServerFeatures.SyncToolSpecification specification(McpSchema.Tool tool) {
    return new McpStatelessServerFeatures.SyncToolSpecification(tool, this::call);
  }

  private McpSchema.CallToolResult call(McpTransportContext context,
      McpSchema.CallToolRequest request) {
    ToolCall call = mapper.toToolCall(request, json);
    ToolGateway current = gateway.get();
    ToolResult result = current == null
        ? ToolResult.rejected(call, NO_TURN)
        : current.call(call);
    return mapper.toCallToolResult(result);
  }

  private static String newToken() {
    byte[] bytes = new byte[TOKEN_BYTES];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
