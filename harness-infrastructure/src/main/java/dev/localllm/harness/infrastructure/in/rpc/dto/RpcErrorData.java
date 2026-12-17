package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Additional data of an error raised by the harness.
 *
 * @param harnessCode six-digit code of the harness exception
 */
public record RpcErrorData(String harnessCode) {
}
