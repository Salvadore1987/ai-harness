package dev.localllm.harness.infrastructure.in.rpc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.infrastructure.in.rpc.dto.RpcRequest;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcSuccess;
import dev.localllm.harness.infrastructure.in.rpc.handlers.RpcErrorReporter;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcEnvelopeMapper;

/**
 * Validates incoming lines as JSON-RPC 2.0 requests and routes them to the {@link RpcMethod}
 * beans; every failure becomes an error response.
 */
@Component
public class RpcDispatcher {

  private static final String JSONRPC = "jsonrpc";
  private static final String ID = "id";
  private static final String METHOD = "method";
  private static final String PARAMS = "params";

  private final Map<String, RpcMethod> methods;
  private final RpcConnection connection;
  private final RpcErrorReporter errorReporter;
  private final RpcEnvelopeMapper envelopes;
  private final JsonMapper jsonMapper;

  /**
   * Creates the dispatcher.
   *
   * @param methods method beans, names must be unique
   * @param connection initialization state
   * @param errorReporter turns failures into error objects
   * @param envelopes wraps results and errors into responses
   * @param jsonMapper mapper of the protocol
   */
  public RpcDispatcher(
      List<RpcMethod> methods,
      RpcConnection connection,
      RpcErrorReporter errorReporter,
      RpcEnvelopeMapper envelopes,
      @Qualifier("rpcJsonMapper") JsonMapper jsonMapper) {
    Map<String, RpcMethod> byName = new HashMap<>();
    for (RpcMethod method : methods) {
      if (byName.putIfAbsent(method.name(), method) != null) {
        throw new IllegalStateException("Two RPC methods are named " + method.name());
      }
    }
    this.methods = Map.copyOf(byName);
    this.connection = connection;
    this.errorReporter = errorReporter;
    this.envelopes = envelopes;
    this.jsonMapper = jsonMapper;
  }

  /**
   * Reads one line as a request.
   *
   * @param line one NDJSON line
   * @return the request
   * @throws RpcProtocolException if the line is not JSON or not a JSON-RPC 2.0 request
   */
  public RpcRequest parse(String line) {
    JsonNode node = readJson(line);
    JsonNode id = requestId(node);
    requireVersion(node, id);
    requireMethod(node, id);
    requireNamedParams(node, id);
    return jsonMapper.treeToValue(node, RpcRequest.class);
  }

  private JsonNode readJson(String line) {
    JsonNode node;
    try {
      node = jsonMapper.readTree(line);
    } catch (JacksonException e) {
      throw new RpcProtocolException(
          RpcProtocol.PARSE_ERROR, "Строка не разбирается как JSON", null);
    }
    if (node.isArray()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_REQUEST, "Пакетные запросы не поддерживаются", null);
    }
    if (!node.isObject()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_REQUEST, "Ожидается объект запроса JSON-RPC 2.0", null);
    }
    return node;
  }

  private static @Nullable JsonNode requestId(JsonNode node) {
    JsonNode id = node.get(ID);
    if (id != null && !id.isNumber() && !id.isString() && !id.isNull()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_REQUEST, "id должен быть числом или строкой", null);
    }
    return id;
  }

  private static void requireVersion(JsonNode node, @Nullable JsonNode id) {
    JsonNode version = node.get(JSONRPC);
    if (version == null || !version.isString() || !RpcProtocol.JSONRPC.equals(version.asString())) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_REQUEST, "Ожидается \"jsonrpc\": \"2.0\"", id);
    }
  }

  private static void requireMethod(JsonNode node, @Nullable JsonNode id) {
    JsonNode method = node.get(METHOD);
    if (method == null || !method.isString() || method.asString().isBlank()) {
      throw new RpcProtocolException(RpcProtocol.INVALID_REQUEST, "Не указан method", id);
    }
  }

  private static void requireNamedParams(JsonNode node, @Nullable JsonNode id) {
    JsonNode params = node.get(PARAMS);
    if (params != null && !params.isObject() && !params.isNull()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "params должен быть объектом с именованными полями", id);
    }
  }

  /**
   * Whether the request runs on the reading thread before the next line is read.
   *
   * @param request parsed request
   * @return {@code true} for {@code initialize} and {@code shutdown}
   */
  public boolean runsOnReader(RpcRequest request) {
    RpcMethod method = methods.get(request.method());
    return method != null && method.runsOnReader();
  }

  /**
   * Whether the server must stop reading after answering this request.
   *
   * @param request parsed request
   * @return {@code true} for {@code shutdown}
   */
  public boolean endsConnection(RpcRequest request) {
    RpcMethod method = methods.get(request.method());
    return method != null && method.endsConnection();
  }

  /**
   * Runs the request. Before {@code initialize} every method except {@code initialize} and
   * {@code shutdown} is refused, unknown ones included.
   *
   * @param request parsed request
   * @return a success or failure response
   */
  public Object execute(RpcRequest request) {
    try {
      RpcMethod method = methods.get(request.method());
      if (!connection.isInitialized() && (method == null || method.requiresInitialization())) {
        throw new RpcProtocolException(
            RpcProtocol.NOT_INITIALIZED, "Сначала вызовите initialize", request.id());
      }
      if (method == null) {
        throw new RpcProtocolException(
            RpcProtocol.METHOD_NOT_FOUND, "Неизвестный метод: " + request.method(), request.id());
      }
      Object result = method.invoke(new RpcParams(request.params(), jsonMapper));
      return envelopes.toSuccess(request.id(), result);
    } catch (RuntimeException e) {
      return failure(request.id(), e);
    }
  }

  /**
   * Lets the method continue once its answer is written; nothing happens after a failure.
   *
   * @param request the answered request
   * @param response what {@link #execute} returned
   */
  public void afterResponse(RpcRequest request, Object response) {
    RpcMethod method = methods.get(request.method());
    if (method != null && response instanceof RpcSuccess) {
      method.afterResponse();
    }
  }

  /**
   * Builds the error response for a failure.
   *
   * @param id id of the request, {@code null} when unknown
   * @param error the failure
   * @return failure response
   */
  public Object failure(@Nullable JsonNode id, RuntimeException error) {
    return envelopes.toFailure(id, errorReporter.toError(error));
  }
}
