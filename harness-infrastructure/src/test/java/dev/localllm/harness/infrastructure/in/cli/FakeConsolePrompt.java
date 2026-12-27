package dev.localllm.harness.infrastructure.in.cli;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.OptionalInt;

/**
 * Prompt that answers from a queue and records the questions. An item of a list is answered with
 * its number, Esc with an empty text.
 */
final class FakeConsolePrompt implements ConsolePrompt {

  private final boolean interactive;
  private final Deque<String> answers = new ArrayDeque<>();
  private final List<String> questions = new ArrayList<>();
  private final List<String> secretQuestions = new ArrayList<>();
  private String standardInput = "";
  private boolean interrupted;
  private Runnable beforeAnswer = () -> { };

  private FakeConsolePrompt(boolean interactive) {
    this.interactive = interactive;
  }

  static FakeConsolePrompt answering(String... answers) {
    FakeConsolePrompt prompt = new FakeConsolePrompt(true);
    prompt.answers.addAll(List.of(answers));
    return prompt;
  }

  static FakeConsolePrompt interrupted() {
    FakeConsolePrompt prompt = new FakeConsolePrompt(true);
    prompt.interrupted = true;
    return prompt;
  }

  static FakeConsolePrompt piped(String standardInput) {
    FakeConsolePrompt prompt = new FakeConsolePrompt(false);
    prompt.standardInput = standardInput;
    return prompt;
  }

  /** Does something while the question is open. */
  void beforeAnswer(Runnable action) {
    beforeAnswer = action;
  }

  List<String> questions() {
    return List.copyOf(questions);
  }

  List<String> secretQuestions() {
    return List.copyOf(secretQuestions);
  }

  @Override
  public boolean interactive() {
    return interactive;
  }

  @Override
  public String ask(String prompt) {
    questions.add(prompt);
    if (interrupted) {
      throw new InputCancelledException();
    }
    beforeAnswer.run();
    return answers.isEmpty() ? "" : answers.poll();
  }

  @Override
  public OptionalInt choose(List<String> choices, String escape) {
    String answer = ask(String.join("\n", choices));
    return answer.isEmpty() ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(answer) - 1);
  }

  @Override
  public String askSecret(String prompt) {
    secretQuestions.add(prompt);
    return answers.isEmpty() ? "" : answers.poll();
  }

  @Override
  public String readStandardInput() {
    return standardInput;
  }
}
