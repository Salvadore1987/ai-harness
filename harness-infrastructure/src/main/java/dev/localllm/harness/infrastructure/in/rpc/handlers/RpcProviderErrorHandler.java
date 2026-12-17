package dev.localllm.harness.infrastructure.in.rpc.handlers;

import java.util.Locale;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.LlmProvider;

/**
 * The provider cannot be used: no key, the key was rejected, or no module.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
public class RpcProviderErrorHandler implements RpcExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof ProviderUnavailableException;
  }

  @Override
  public String describe(Throwable error) {
    ProviderUnavailableException unavailable = (ProviderUnavailableException) error;
    LlmProvider provider = unavailable.getProvider();
    String prefix = "Провайдер " + provider.name().toLowerCase(Locale.ROOT) + " недоступен";
    return switch (provider) {
      case ANTHROPIC -> switch (unavailable.getReason()) {
        case NOT_CONFIGURED -> prefix + ": задайте ANTHROPIC_API_KEY в окружении";
        case CREDENTIALS_REJECTED -> prefix + ": Claude API отклонил ключ, проверьте "
            + "ANTHROPIC_API_KEY";
      };
      case OLLAMA -> prefix;
    };
  }
}
