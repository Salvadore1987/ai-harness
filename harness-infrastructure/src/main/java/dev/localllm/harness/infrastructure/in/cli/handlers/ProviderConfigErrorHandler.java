package dev.localllm.harness.infrastructure.in.cli.handlers;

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
 * Describes refused changes of the provider configuration: an invalid draft, an id that is taken
 * or unknown, a provider of the environment, the provider in use.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ProviderConfigErrorHandler implements CliExceptionHandler {

  private static final Map<Problem, String> PROBLEMS = new EnumMap<>(Map.of(
      Problem.UNKNOWN_PRESET, "нет такого шаблона, список шаблонов покажет harness providers add",
      Problem.PRESET_CHANGED, "шаблон сохранённого провайдера менять нельзя",
      Problem.DISPLAY_NAME, "название пустое или слишком длинное",
      Problem.BASE_URL, "нужен адрес API вида http(s)://…, --base-url",
      Problem.DEFAULT_MODEL, "нужна модель по умолчанию, --model",
      Problem.MODELS, "у модели нет имени, имя повторяется или окно не больше нуля",
      Problem.HEADERS, "неверное имя заголовка или перевод строки в значении",
      Problem.CONTEXT_LENGTH, "запасное окно должно быть больше нуля",
      Problem.OPTIONS, "у шаблона нет такой настройки или она не принимает это значение",
      Problem.KEY_REQUIRED,
      "провайдеру нужен API-ключ: введите его или передайте через --api-key-stdin"));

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
      case InvalidProviderDefinitionException invalid ->
          "Настройки провайдера не приняты: " + problem(invalid.getProblem()) + " ("
              + invalid.getDetail() + ")";
      case ProviderAlreadyExistsException taken -> "Провайдер " + taken.getProvider()
          + " уже есть. Изменить: harness providers edit " + taken.getProvider();
      case ProviderNotFoundException missing -> "Провайдер " + missing.getProvider()
          + " не настроен. Список: harness providers list";
      case ReadOnlyProviderException readOnly -> "Провайдер " + readOnly.getProvider()
          + " задан переменными окружения; здесь его не изменить и не удалить";
      case ActiveProviderDeletionException active -> "Провайдер " + active.getProvider()
          + " сейчас используется или задан стартовым; сначала выберите другой";
      default -> String.valueOf(error.getMessage());
    };
  }

  private static String problem(Problem problem) {
    return PROBLEMS.getOrDefault(problem, problem.name());
  }
}
