package dev.localllm.harness.infrastructure.in.shared;

import dev.localllm.harness.application.model.AgentProblem;

/**
 * Describes the problems of an agent for people: {@code нет такого скилла (java-review)}.
 */
public final class AgentProblemTexts {

  private AgentProblemTexts() {
  }

  /**
   * Describes a problem.
   *
   * @param problem the problem
   * @return what is wrong and the wrong value
   */
  public static String describe(AgentProblem problem) {
    String text = switch (problem.kind()) {
      case INVALID_NAME ->
          "имя — до 64 символов: строчные латинские буквы, цифры и дефисы";
      case FIELD_REQUIRED -> "не хватает поля";
      case INVALID_VALUE -> "недопустимое значение поля";
      case UNKNOWN_PROVIDER -> "провайдер не настроен";
      case UNKNOWN_SKILL -> "нет такого скилла";
      case IGNORED_FIELD -> "поле не применяется";
    };
    String detail = problem.detail();
    return detail == null || detail.isEmpty() ? text : text + " (" + detail + ")";
  }
}
