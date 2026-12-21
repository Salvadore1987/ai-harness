package dev.localllm.harness.infrastructure.out.console;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowRun;

/**
 * The failure of a node in words for the terminal: the reason, what to do and, when the node ran
 * out of visits, which node kept sending it back. The desktop client says the same.
 */
final class NodeFailureText {

  /** Visits a node gets when {@code maxVisits} is absent, as in the runner. */
  private static final int DEFAULT_MAX_VISITS = 3;
  private static final int ANSWER_CHARS = 400;

  private NodeFailureText() {
  }

  /**
   * Explains the failure of a node.
   *
   * @param run the run with the failed node
   * @param node id of the failed node
   * @return the reason first, then the lines that explain it; the original message is the last
   */
  static List<String> lines(WorkflowRun run, String node) {
    NodeFailure failure = run.node(node).failure();
    if (failure == null) {
      return List.of("ошибка");
    }
    String[] words = words(failure.reason());
    List<String> lines = new ArrayList<>(List.of(words[0]));
    if (failure.reason() == Reason.VISIT_LIMIT) {
      int limit = Objects.requireNonNullElse(run.definitionOf(node).maxVisits(),
          DEFAULT_MAX_VISITS);
      lines.add(node + " выполнялся " + times(run.node(node).visits())
          + ", лимит maxVisits — " + limit + ".");
      run.definition().nodes().forEach((id, definition) -> {
        if (lines.size() == 2 && sentBack(run, id, definition, node)) {
          NodeState sender = run.node(id);
          lines.add("Последним его вернул " + id + " с исходом " + sender.outcome() + ":");
          lines.add("  " + excerpt(sender.answer()).replace("\n", "\n  "));
        }
      });
    }
    lines.add(words[1]);
    lines.add("Подробности: " + failure.message());
    return lines;
  }

  /** The reason and what to do about it. */
  private static String[] words(Reason reason) {
    return switch (reason) {
      case VISIT_LIMIT -> new String[] {"узел исчерпал лимит посещений",
          "Ослабьте требования того, кто возвращает узел, поднимите maxVisits или продолжите "
              + "запуск: продолжение даёт узлу ещё столько же посещений."};
      case OUTCOME_MISSING -> new String[] {"агент не выбрал исход даже после напоминания",
          "Напишите в промпте, когда какой исход выбирать, или возьмите модель, которая лучше "
              + "вызывает инструменты."};
      case EMPTY_ANSWER -> new String[] {
          "агент закончил ход пустым ответом даже после напоминания",
          "Выключите thinking у узла или возьмите другую модель."};
      case PROMPT_TOO_LONG -> new String[] {"промпт узла не помещается в окно контекста модели",
          "Сократите промпт, уберите из него большие ответы других узлов или возьмите модель с "
              + "большим окном."};
      case ANSWER_CUT_SHORT -> new String[] {"ответ модели оборвался на середине",
          "Продолжите запуск. Если повторяется, проверьте модель и её сервер."};
      case UNKNOWN_TOOL -> new String[] {"у узла указан инструмент, которого нет в harness",
          "Уберите инструмент из узла или подключите MCP-сервер, который его даёт."};
      case ERROR -> new String[] {"ошибка модели или инструмента",
          "Исправьте причину и продолжите запуск."};
    };
  }

  private static boolean sentBack(WorkflowRun run, String id, WorkflowNode definition,
      String node) {
    String outcome = run.node(id).outcome();
    return !id.equals(node) && outcome != null
        && definition.outcomes().getOrDefault(outcome, List.of()).contains(node);
  }

  private static String excerpt(@Nullable String answer) {
    String text = answer == null ? "" : answer.strip();
    return text.length() > ANSWER_CHARS ? text.substring(0, ANSWER_CHARS) + "…" : text;
  }

  /** {@code 1 раз}, {@code 3 раза}, {@code 5 раз}. */
  static String times(int count) {
    int lastTwo = count % 100;
    int last = count % 10;
    boolean few = last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14);
    return count + (few ? " раза" : " раз");
  }
}
