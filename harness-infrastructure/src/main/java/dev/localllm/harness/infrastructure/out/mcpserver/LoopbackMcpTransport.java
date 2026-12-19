package dev.localllm.harness.infrastructure.out.mcpserver;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpStatelessServerTransport;
import reactor.core.publisher.Mono;

/**
 * Streamable HTTP transport of the stateless MCP server on the JDK HTTP server.
 *
 * <p>Every request is checked before it reaches the MCP handler: the peer must be on loopback,
 * {@code Host} must name the server address, a request with {@code Origin} is refused (a browser
 * sends it, Claude Code does not), and the bearer token must match, compared in constant time.
 * {@code POST} with a JSON-RPC request is answered with {@code application/json}, a notification
 * or a response with {@code 202}, anything else with {@code 405}: the server sends no SSE stream.
 *
 * <p>{@code notifications/cancelled} interrupts the thread that runs the named request, because
 * the stateless handler of the SDK does not link the notification to the running call.
 */
final class LoopbackMcpTransport implements McpStatelessServerTransport, HttpHandler {

  private static final Logger log = LoggerFactory.getLogger(LoopbackMcpTransport.class);

  private static final String CANCELLED = "notifications/cancelled";
  private static final String BEARER = "Bearer ";
  private static final int MAX_BODY_BYTES = 16 * 1024 * 1024;
  private static final int OK = 200;
  private static final int ACCEPTED = 202;
  private static final int BAD_REQUEST = 400;
  private static final int UNAUTHORIZED = 401;
  private static final int FORBIDDEN = 403;
  private static final int METHOD_NOT_ALLOWED = 405;
  private static final int TOO_LARGE = 413;
  private static final int NO_BODY = -1;

  private final McpJsonMapper json;
  private final byte[] token;
  private final Map<String, Thread> running = new ConcurrentHashMap<>();
  private volatile @Nullable McpStatelessServerHandler handler;
  private volatile @Nullable String expectedHost;

  /**
   * Creates the transport.
   *
   * @param json reads and writes JSON-RPC messages
   * @param token bearer token the client must send
   */
  LoopbackMcpTransport(McpJsonMapper json, String token) {
    this.json = json;
    this.token = (BEARER + token).getBytes(StandardCharsets.UTF_8);
  }

  /**
   * Accepts requests for the address the server listens on.
   *
   * @param address bound address
   */
  void listenOn(InetSocketAddress address) {
    expectedHost = address.getAddress().getHostAddress() + ":" + address.getPort();
  }

  /**
   * Interrupts every request that is still running.
   */
  void interruptAll() {
    running.values().forEach(Thread::interrupt);
  }

  @Override
  public void setMcpHandler(McpStatelessServerHandler mcpHandler) {
    this.handler = mcpHandler;
  }

  @Override
  public Mono<Void> closeGracefully() {
    return Mono.fromRunnable(this::interruptAll);
  }

  @Override
  public void handle(HttpExchange exchange) throws IOException {
    try (exchange) {
      int refusal = refusal(exchange);
      if (refusal != 0) {
        exchange.sendResponseHeaders(refusal, NO_BODY);
        return;
      }
      if (!"POST".equals(exchange.getRequestMethod())) {
        exchange.getResponseHeaders().set("Allow", "POST");
        exchange.sendResponseHeaders(METHOD_NOT_ALLOWED, NO_BODY);
        return;
      }
      byte[] body = readBody(exchange.getRequestBody());
      if (body == null) {
        exchange.sendResponseHeaders(TOO_LARGE, NO_BODY);
        return;
      }
      McpSchema.JSONRPCMessage message;
      try {
        message = McpSchema.deserializeJsonRpcMessage(
            json, new String(body, StandardCharsets.UTF_8));
      } catch (IOException | IllegalArgumentException e) {
        exchange.sendResponseHeaders(BAD_REQUEST, NO_BODY);
        return;
      }
      dispatch(exchange, message);
    }
  }

  /** HTTP status of a refused request, {@code 0} if the request may pass. */
  private int refusal(HttpExchange exchange) {
    if (!exchange.getRemoteAddress().getAddress().isLoopbackAddress()
        || exchange.getRequestHeaders().containsKey("Origin")
        || !String.valueOf(expectedHost).equals(exchange.getRequestHeaders().getFirst("Host"))) {
      return FORBIDDEN;
    }
    String authorization = exchange.getRequestHeaders().getFirst("Authorization");
    if (authorization == null || !MessageDigest.isEqual(
        token, authorization.getBytes(StandardCharsets.UTF_8))) {
      return UNAUTHORIZED;
    }
    return 0;
  }

  private void dispatch(HttpExchange exchange, McpSchema.JSONRPCMessage message)
      throws IOException {
    McpStatelessServerHandler current = handler;
    if (current == null) {
      throw new IllegalStateException("MCP handler is not set");
    }
    switch (message) {
      case McpSchema.JSONRPCRequest request -> {
        McpSchema.JSONRPCResponse response = handleRequest(current, request);
        byte[] payload = json.writeValueAsBytes(response);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(OK, payload.length);
        exchange.getResponseBody().write(payload);
      }
      case McpSchema.JSONRPCNotification notification -> {
        if (CANCELLED.equals(notification.method())) {
          cancel(notification.params());
        } else {
          current.handleNotification(McpTransportContext.EMPTY, notification).block();
        }
        exchange.sendResponseHeaders(ACCEPTED, NO_BODY);
      }
      default -> exchange.sendResponseHeaders(ACCEPTED, NO_BODY);
    }
  }

  private McpSchema.JSONRPCResponse handleRequest(
      McpStatelessServerHandler current, McpSchema.JSONRPCRequest request) {
    String id = String.valueOf(request.id());
    running.put(id, Thread.currentThread());
    try {
      McpSchema.JSONRPCResponse response =
          current.handleRequest(McpTransportContext.EMPTY, request).block();
      return response != null ? response : error(request, "No response");
    } catch (RuntimeException e) {
      log.debug("MCP request {} failed", request.method(), e);
      return error(request, String.valueOf(e.getMessage()));
    } finally {
      running.remove(id);
      // The thread serves one request; a cancellation that came late must not leak.
      Thread.interrupted();
    }
  }

  private void cancel(@Nullable Object params) {
    if (params instanceof Map<?, ?> map && map.get("requestId") != null) {
      Thread thread = running.get(String.valueOf(map.get("requestId")));
      if (thread != null) {
        thread.interrupt();
      }
    }
  }

  private static McpSchema.JSONRPCResponse error(McpSchema.JSONRPCRequest request,
      String message) {
    return McpSchema.JSONRPCResponse.error(request.id(),
        new McpSchema.JSONRPCResponse.JSONRPCError(
            McpSchema.ErrorCodes.INTERNAL_ERROR, message));
  }

  /** Reads the body, or returns {@code null} if it is larger than the limit. */
  private static byte @Nullable [] readBody(InputStream body) throws IOException {
    byte[] bytes = body.readNBytes(MAX_BODY_BYTES + 1);
    return bytes.length > MAX_BODY_BYTES ? null : bytes;
  }
}
