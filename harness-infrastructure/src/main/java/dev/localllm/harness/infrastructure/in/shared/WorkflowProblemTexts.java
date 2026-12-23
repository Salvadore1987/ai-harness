package dev.localllm.harness.infrastructure.in.shared;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;

/**
 * Describes the problems of a workflow for people: {@code plan: у провайдера нет модели (qwen9)}.
 */
public final class WorkflowProblemTexts {

  private static final Map<Kind, String> TEXTS = new EnumMap<>(Map.ofEntries(
      Map.entry(Kind.INVALID_NAME, "имя — строчные латинские буквы, цифры и дефисы"),
      Map.entry(Kind.NO_NODES, "нет узлов"),
      Map.entry(Kind.UNKNOWN_START, "первый узел не задан или не существует"),
      Map.entry(Kind.INVALID_NODE_ID, "недопустимый id узла"),
      Map.entry(Kind.FIELD_REQUIRED, "не хватает поля"),
      Map.entry(Kind.FIELD_NOT_ALLOWED, "поле не нужно этому узлу"),
      Map.entry(Kind.UNKNOWN_AGENT, "нет такого агента"),
      Map.entry(Kind.INVALID_AGENT, "у агента есть ошибки"),
      Map.entry(Kind.INVALID_MAX_VISITS, "maxVisits — от 1 до 20"),
      Map.entry(Kind.INVALID_ON_LIMIT, "onLimit ведёт не к узлу решения"),
      Map.entry(Kind.TOOL_NOT_ALLOWED, "инструмент не работает в узле"),
      Map.entry(Kind.NO_OUTCOMES, "нет исходов"),
      Map.entry(Kind.INVALID_JOIN_OUTCOMES, "у join ровно один исход done"),
      Map.entry(Kind.INVALID_OUTCOME, "недопустимое имя исхода"),
      Map.entry(Kind.OUTCOME_WITHOUT_TARGET, "исход никуда не ведёт"),
      Map.entry(Kind.DUPLICATE_TARGET, "исход дважды ведёт к одному узлу"),
      Map.entry(Kind.UNKNOWN_TARGET, "исход ведёт к несуществующему узлу"),
      Map.entry(Kind.UNKNOWN_TEMPLATE_NAME, "в шаблоне неизвестное имя"),
      Map.entry(Kind.UNREACHABLE, "от первого узла сюда не дойти"),
      Map.entry(Kind.NO_PATH_TO_END, "отсюда нет пути к end"),
      Map.entry(Kind.EMPTY_BRANCH, "ветка сразу ведёт в join"),
      Map.entry(Kind.BRANCH_LEAVES_FORK, "ветка уходит в end или назад без join"),
      Map.entry(Kind.NESTED_FORK, "ветка снова разветвляется"),
      Map.entry(Kind.SHARED_BRANCH_NODE, "у веток общий узел"),
      Map.entry(Kind.BRANCHES_DO_NOT_MEET, "ветки не сходятся в одном join"),
      Map.entry(Kind.BRANCH_ENTERED_FROM_OUTSIDE, "в ветку ведёт узел снаружи"),
      Map.entry(Kind.JOIN_ENTERED_FROM_OUTSIDE, "в join ведёт узел вне веток"),
      Map.entry(Kind.JOIN_WITHOUT_FORK, "к join не ведёт ни одно разветвление"),
      Map.entry(Kind.PARALLEL_WRITERS, "файлы меняют несколько параллельных веток"),
      Map.entry(Kind.PROVIDER_NOT_FOUND, "провайдер не настроен"),
      Map.entry(Kind.PROVIDER_UNAVAILABLE, "провайдер недоступен"),
      Map.entry(Kind.MODEL_NOT_FOUND, "у провайдера нет модели"),
      Map.entry(Kind.MODEL_WITHOUT_TOOLS, "модель не вызывает инструменты"),
      Map.entry(Kind.MODEL_WITHOUT_THINKING, "модель не умеет размышлять"),
      Map.entry(Kind.TOOL_NOT_FOUND, "инструмент не зарегистрирован"),
      Map.entry(Kind.NO_KNOWLEDGE, "в проекте нет включённых коллекций базы знаний")));

  private WorkflowProblemTexts() {
  }

  /**
   * Describes a problem.
   *
   * @param problem the problem
   * @return the node, what is wrong and the wrong value
   */
  public static String describe(WorkflowProblem problem) {
    String node = problem.node();
    return (node == null ? "" : node + ": ") + explain(problem);
  }

  /**
   * Describes a problem without its node, for a client that shows it on the node.
   *
   * @param problem the problem
   * @return what is wrong and the wrong value
   */
  public static String explain(WorkflowProblem problem) {
    String detail = problem.detail();
    return TEXTS.getOrDefault(problem.kind(), problem.kind().name().toLowerCase(Locale.ROOT))
        + (detail == null ? "" : " (" + detail + ")");
  }
}
