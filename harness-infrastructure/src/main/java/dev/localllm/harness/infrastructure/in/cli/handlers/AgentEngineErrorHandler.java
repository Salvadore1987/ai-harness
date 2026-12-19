package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * Describes failures of the agent engine of a provider, such as Claude Code: it could not start
 * a turn, or the turn ended with an error.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 13)
public class AgentEngineErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof AgentEngineUnavailableException
        || error instanceof AgentEngineFailedException;
  }

  @Override
  public String describe(Throwable error) {
    if (error instanceof AgentEngineUnavailableException unavailable) {
      return name(unavailable.getProvider(), unavailable.getKind()) + " не запустился: "
          + unavailable.getDetail() + hint(unavailable.getProvider(), unavailable.getKind());
    }
    AgentEngineFailedException failed = (AgentEngineFailedException) error;
    return name(failed.getProvider(), failed.getKind()) + " завершил ход с ошибкой: "
        + failed.getDetail();
  }

  private static String name(ProviderId provider, ProviderKind kind) {
    return kind == ProviderKind.CLAUDE_CODE
        ? "Claude Code (" + provider + ")" : "Провайдер " + provider;
  }

  private static String hint(ProviderId provider, ProviderKind kind) {
    if (kind != ProviderKind.CLAUDE_CODE) {
      return "";
    }
    return ". Проверьте claude --version и вход (claude /login) "
        + "или ключ режима api-key; путь к claude: harness providers edit " + provider
        + " --option executable=<путь>";
  }
}
