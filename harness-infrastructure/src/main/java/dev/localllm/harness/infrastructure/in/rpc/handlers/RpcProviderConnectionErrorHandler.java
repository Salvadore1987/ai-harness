package dev.localllm.harness.infrastructure.in.rpc.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderConnectionException;

/**
 * Describes a failed try of a provider for the client by its reason.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 11)
public class RpcProviderConnectionErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof ProviderConnectionException;
  }

  @Override
  public String describe(Throwable error) {
    ProviderConnectionException failed = (ProviderConnectionException) error;
    String provider = "Провайдер " + failed.getProvider();
    return switch (failed.getReason()) {
      case UNREACHABLE -> provider + " не отвечает, проверьте адрес и сеть: "
          + failed.getDetail();
      case CREDENTIALS_REJECTED -> provider + " отклонил API-ключ";
      case MODEL_NOT_FOUND -> provider + " не знает модель по умолчанию: " + failed.getDetail();
      case FAILED -> provider + " ответил ошибкой: " + failed.getDetail();
    };
  }
}
