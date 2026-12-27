package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.OptionalInt;

/**
 * Questions to the person at the terminal, for commands that ask for what their options leave
 * out.
 */
public interface ConsolePrompt {

  /**
   * Tells whether a person can answer: the terminal is not a pipe or a file.
   *
   * @return {@code true} for an interactive terminal
   */
  boolean interactive();

  /**
   * Asks for a line of text.
   *
   * @param prompt question shown before the input
   * @return the answer without surrounding blanks; empty if the input ended
   * @throws InputCancelledException if the person pressed Ctrl+C
   */
  String ask(String prompt);

  /**
   * Asks for a line of text that a command cannot work without.
   *
   * @param prompt question shown before the input
   * @return the answer without surrounding blanks, never empty
   * @throws InputCancelledException if there is no answer or the person pressed Ctrl+C
   */
  default String require(String prompt) {
    String answer = ask(prompt);
    if (answer.isEmpty()) {
      throw new InputCancelledException();
    }
    return answer;
  }

  /**
   * Lets the person pick an item of a list. What they typed before the list appeared is dropped.
   *
   * @param choices the items, the first one is selected
   * @param escape what Esc does, for the hint under the list
   * @return index of the item; empty after Esc or if the input ended
   * @throws InputCancelledException if the person pressed Ctrl+C
   */
  OptionalInt choose(List<String> choices, String escape);

  /**
   * Asks for a secret without showing what is typed.
   *
   * @param prompt question shown before the input
   * @return the answer without surrounding blanks; empty if the input ended
   * @throws InputCancelledException if the person pressed Ctrl+C
   */
  String askSecret(String prompt);

  /**
   * Reads the first line of the standard input, for a secret passed through a pipe.
   *
   * @return the line without surrounding blanks; empty if there is none
   */
  String readStandardInput();
}
