package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.function.Function;

import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.LineReader;
import org.jline.reader.ParsedLine;

/**
 * Completes the first argument of a slash command, such as the provider id of
 * {@code /provider}.
 */
public final class SlashArgumentCompleter implements Completer {

  private final Function<String, List<String>> arguments;

  /**
   * Creates the completer.
   *
   * @param arguments candidates by command name, such as {@code /provider}
   */
  public SlashArgumentCompleter(Function<String, List<String>> arguments) {
    this.arguments = arguments;
  }

  @Override
  public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
    List<String> words = line.words();
    if (line.wordIndex() != 1 || words.isEmpty() || !words.get(0).startsWith("/")) {
      return;
    }
    arguments.apply(words.get(0)).forEach(argument -> candidates.add(new Candidate(argument)));
  }
}
