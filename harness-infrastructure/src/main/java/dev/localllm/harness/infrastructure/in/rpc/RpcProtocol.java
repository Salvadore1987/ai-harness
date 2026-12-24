package dev.localllm.harness.infrastructure.in.rpc;

/**
 * Constants of the desktop protocol: JSON-RPC version, protocol version and the error codes that
 * are not codes of harness exceptions.
 */
public final class RpcProtocol {

  /** Value of the {@code jsonrpc} member of every message. */
  public static final String JSONRPC = "2.0";

  /** Version of the desktop protocol; the client and the harness must agree on its major part. */
  public static final String VERSION = "4.2";

  /** The line is not valid JSON. */
  public static final int PARSE_ERROR = -32_700;

  /** The JSON is not a JSON-RPC 2.0 request. */
  public static final int INVALID_REQUEST = -32_600;

  /** No such method. */
  public static final int METHOD_NOT_FOUND = -32_601;

  /** The params do not fit the method. */
  public static final int INVALID_PARAMS = -32_602;

  /** A method other than {@code initialize} or {@code shutdown} arrived before initialization. */
  public static final int NOT_INITIALIZED = -32_002;

  /** The client speaks another major version of the protocol. */
  public static final int UNSUPPORTED_VERSION = -32_003;

  /** Code of a failure that is neither a protocol error nor a harness exception. */
  public static final String UNEXPECTED_CODE = "999999";

  private RpcProtocol() {
  }

  /**
   * Whether a client knows the fields that tell the work of an agent from that of the chat. An
   * older one would show it as its own.
   *
   * @param version version of the client, of a supported major part
   * @return {@code true} from version {@code 4.2}
   */
  public static boolean knowsAgents(String version) {
    return !version.strip().matches("\\d+(\\.[01](\\..*)?)?");
  }

  /**
   * Major part of a version: the text before the first dot.
   *
   * @param version version such as {@code 1} or {@code 1.2}
   * @return major part
   */
  public static String major(String version) {
    int dot = version.indexOf('.');
    return (dot < 0 ? version : version.substring(0, dot)).strip();
  }
}
