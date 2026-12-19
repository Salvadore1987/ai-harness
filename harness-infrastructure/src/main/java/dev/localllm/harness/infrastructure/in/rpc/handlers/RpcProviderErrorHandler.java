package dev.localllm.harness.infrastructure.in.rpc.handlers;


import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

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
    ProviderId provider = unavailable.getProvider();
    String prefix = "Провайдер " + provider + " недоступен";
    ProviderKind kind = unavailable.getKind();
    if (kind == null) {
      // Without its key the environment has no Claude API provider at all.
      return ProviderId.ANTHROPIC.equals(provider)
          ? prefix + ": задайте ANTHROPIC_API_KEY в окружении"
          : prefix + ": такой провайдер не настроен";
    }
    return switch (kind) {
      case ANTHROPIC -> prefix + ": " + claudeHint(unavailable.getReason());
      case OPENAI_COMPATIBLE -> prefix + ": " + openAiHint(unavailable.getReason());
      case OLLAMA -> prefix;
      case CLAUDE_CODE -> prefix + ": проверьте, что claude установлен и выполнен вход";
    };
  }

  private static String claudeHint(ProviderUnavailableException.Reason reason) {
    return switch (reason) {
      case NOT_CONFIGURED -> "задайте ANTHROPIC_API_KEY в окружении";
      case CREDENTIALS_REJECTED -> "Claude API отклонил ключ, проверьте ANTHROPIC_API_KEY";
    };
  }

  private static String openAiHint(ProviderUnavailableException.Reason reason) {
    return switch (reason) {
      case NOT_CONFIGURED -> "у провайдера нет API-ключа";
      case CREDENTIALS_REJECTED -> "провайдер отклонил API-ключ, проверьте его";
    };
  }
}
