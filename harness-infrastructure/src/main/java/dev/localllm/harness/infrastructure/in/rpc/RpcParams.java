package dev.localllm.harness.infrastructure.in.rpc;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Named parameters of a request, read into the record a method expects.
 */
public final class RpcParams {

  private final @Nullable JsonNode node;
  private final JsonMapper jsonMapper;

  /**
   * Wraps the parameters.
   *
   * @param node {@code params} member, {@code null} when absent
   * @param jsonMapper mapper of the protocol
   */
  public RpcParams(@Nullable JsonNode node, JsonMapper jsonMapper) {
    this.node = node;
    this.jsonMapper = jsonMapper;
  }

  /**
   * Reads the parameters; absent parameters read as an empty object.
   *
   * @param type record of the parameters
   * @param <T> type of the record
   * @return parameters
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if they do not fit
   */
  public <T> T read(Class<T> type) {
    JsonNode source = node == null || node.isNull() ? jsonMapper.createObjectNode() : node;
    try {
      return jsonMapper.treeToValue(source, type);
    } catch (JacksonException e) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Неверные параметры: " + e.getOriginalMessage(), null);
    }
  }

  /**
   * Checks a parameter the method cannot do without.
   *
   * @param value the parameter
   * @param name its name, for the error
   * @param <T> its type
   * @return the parameter
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent or blank
   */
  public static <T> T required(@Nullable T value, String name) {
    if (value == null || (value instanceof String text && text.isBlank())) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS, "Не указан " + name, null);
    }
    return value;
  }

  /**
   * Reads a project directory.
   *
   * @param cwd absolute path of an existing directory
   * @return normalized path
   * @throws RpcProtocolException with {@link RpcProtocol#INVALID_PARAMS} if it is absent,
   *     relative or not a directory
   */
  public static Path directory(@Nullable String cwd) {
    Path path;
    try {
      path = Path.of(required(cwd, "cwd"));
    } catch (InvalidPathException e) {
      throw new RpcProtocolException(RpcProtocol.INVALID_PARAMS, "Неверный путь: " + cwd, null);
    }
    if (!path.isAbsolute()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "cwd должен быть абсолютным путём: " + cwd, null);
    }
    if (!Files.isDirectory(path)) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Директория не найдена: " + cwd, null);
    }
    return path.normalize();
  }
}
