package dev.localllm.harness.infrastructure.out.console;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.VisitLoop;
import dev.localllm.harness.application.model.WorkflowRun;

/**
 * The failure of a node in words for the terminal: the reason, what to do and, when the node ran
 * out of visits, which node kept sending it back. The desktop client says the same.
 */
final class NodeFailureText {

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
      VisitLoop loop = VisitLoop.of(run, node);
      lines.add(node + " выполнялся " + VisitLoop.times(loop.visits())
          + ", лимит maxVisits — " + loop.limit() + ".");
      if (loop.sender() != null) {
        lines.add("Последним его вернул " + loop.sender() + " с исходом " + loop.outcome() + ":");
        lines.add("  " + loop.excerpt().replace("\n", "\n  "));
      }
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
}
