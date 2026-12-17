package dev.localllm.harness.infrastructure.in.rpc;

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
}
