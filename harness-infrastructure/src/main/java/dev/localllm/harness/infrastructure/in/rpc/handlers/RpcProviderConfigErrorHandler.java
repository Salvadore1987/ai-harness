package dev.localllm.harness.infrastructure.in.rpc.handlers;

import java.util.EnumMap;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ActiveProviderDeletionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderAlreadyExistsException;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;

/**
 * Describes refused changes of the provider configuration for the client; the error code tells
 * the form which field to mark.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RpcProviderConfigErrorHandler implements RpcExceptionHandler {

  private static final Map<Problem, String> PROBLEMS = new EnumMap<>(Map.of(
      Problem.UNKNOWN_PRESET, "нет такого шаблона",
      Problem.PRESET_CHANGED, "шаблон сохранённого провайдера менять нельзя",
      Problem.DISPLAY_NAME, "название пустое или слишком длинное",
      Problem.BASE_URL, "нужен адрес API вида http(s)://…",
      Problem.DEFAULT_MODEL, "нужна модель по умолчанию",
      Problem.MODELS, "у модели нет имени, имя повторяется или окно не больше нуля",
      Problem.HEADERS, "неверное имя заголовка или перевод строки в значении",
      Problem.CONTEXT_LENGTH, "запасное окно должно быть больше нуля",
      Problem.OPTIONS, "у шаблона нет такой настройки или она не принимает это значение",
      Problem.KEY_REQUIRED, "провайдеру нужен API-ключ"));

  @Override
  public boolean supports(Throwable error) {
    return error instanceof InvalidProviderDefinitionException
        || error instanceof ProviderAlreadyExistsException
        || error instanceof ProviderNotFoundException
        || error instanceof ReadOnlyProviderException
        || error instanceof ActiveProviderDeletionException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case InvalidProviderDefinitionException invalid -> "Настройки провайдера не приняты: "
          + PROBLEMS.getOrDefault(invalid.getProblem(), invalid.getProblem().name()) + " ("
          + invalid.getDetail() + ")";
      case ProviderAlreadyExistsException taken ->
          "Провайдер " + taken.getProvider() + " уже есть";
      case ProviderNotFoundException missing ->
          "Провайдер " + missing.getProvider() + " не настроен";
      case ReadOnlyProviderException readOnly -> "Провайдер " + readOnly.getProvider()
          + " задан переменными окружения и не меняется из приложения";
      case ActiveProviderDeletionException active -> "Провайдер " + active.getProvider()
          + " используется текущей сессией; сначала переключитесь на другой";
      default -> String.valueOf(error.getMessage());
    };
  }
}
