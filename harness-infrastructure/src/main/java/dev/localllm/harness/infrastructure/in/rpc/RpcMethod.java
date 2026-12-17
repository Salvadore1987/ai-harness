package dev.localllm.harness.infrastructure.in.rpc;

/**
 * One method of the desktop protocol.
 */
public interface RpcMethod {

  /**
   * Method name, such as {@code session.start}.
   *
   * @return method name
   */
  String name();

  /**
   * Whether the method is refused before {@code initialize}.
   *
   * @return {@code true} for every method except {@code initialize} and {@code shutdown}
   */
  default boolean requiresInitialization() {
    return true;
  }

  /**
   * Whether the method runs on the reading thread, so that requests after it see its effect.
   *
   * @return {@code true} for {@code initialize} and {@code shutdown}
   */
  default boolean runsOnReader() {
    return false;
  }

  /**
   * Whether the server stops reading requests after this method has answered.
   *
   * @return {@code true} only for {@code shutdown}
   */
  default boolean endsConnection() {
    return false;
  }

  /**
   * Runs after a successful answer has been written, for work that must not overtake it, such as
   * the notifications of a turn.
   */
  default void afterResponse() {
  }

  /**
   * Runs the method.
   *
   * @param params parameters of the request
   * @return result, serialized as the {@code result} member
   */
  Object invoke(RpcParams params);
}
