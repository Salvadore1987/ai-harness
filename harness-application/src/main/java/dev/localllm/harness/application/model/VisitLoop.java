package dev.localllm.harness.application.model;

import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * How a node used up its visits: how often it ran and which node sent it back last.
 *
 * @param node id of the node
 * @param visits how often the run entered it
 * @param limit its {@code maxVisits}
 * @param sender node whose last outcome leads to it, {@code null} if none did
 * @param outcome that outcome, {@code null} without a sender
 * @param excerpt beginning of the last answer of the sender, empty without one
 */
public record VisitLoop(String node, int visits, int limit, @Nullable String sender,
    @Nullable String outcome, String excerpt) {

  private static final int ANSWER_CHARS = 400;

  /**
   * Looks at a node of a run.
   *
   * @param run the run
   * @param node id of the node
   * @return its loop
   */
  public static VisitLoop of(WorkflowRun run, String node) {
    int limit = Objects.requireNonNullElse(run.definitionOf(node).maxVisits(),
        WorkflowNode.DEFAULT_MAX_VISITS);
    return run.definition().nodes().entrySet().stream()
        .filter(entry -> sentBack(run, entry.getKey(), entry.getValue(), node))
        .findFirst()
        .map(entry -> new VisitLoop(node, run.node(node).visits(), limit, entry.getKey(),
            run.node(entry.getKey()).outcome(), excerpt(run.node(entry.getKey()).answer())))
        .orElse(new VisitLoop(node, run.node(node).visits(), limit, null, null, ""));
  }

  /**
   * The loop in words, for the question of a decision.
   *
   * @return lines of text
   */
  public String text() {
    String head = "Узел " + node + " выполнялся " + times(visits) + " и исчерпал лимит maxVisits ("
        + limit + ").";
    return sender == null ? head : String.join("\n", List.of(head,
        "Последним его вернул " + sender + " с исходом " + outcome + ":", excerpt));
  }

  /**
   * Counts in words: {@code 1 раз}, {@code 3 раза}, {@code 5 раз}.
   *
   * @param count the number
   * @return the number with its word
   */
  public static String times(int count) {
    int lastTwo = count % 100;
    int last = count % 10;
    boolean few = last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14);
    return count + (few ? " раза" : " раз");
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
}
