package dev.localllm.harness.infrastructure.in.rpc.handlers;

/**
 * Describes one kind of failure for the desktop client.
 *
 * <p>Unlike the CLI texts, the messages do not refer to slash commands.
 */
public interface RpcExceptionHandler {

  /**
   * Whether this handler describes the failure.
   *
   * @param error the failure
   * @return {@code true} if supported
   */
  boolean supports(Throwable error);

  /**
   * User-facing message in Russian.
   *
   * @param error a supported failure
   * @return message
   */
  String describe(Throwable error);
}
