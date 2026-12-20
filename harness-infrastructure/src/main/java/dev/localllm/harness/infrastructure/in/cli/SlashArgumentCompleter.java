package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.function.Function;

import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.LineReader;
import org.jline.reader.ParsedLine;

/**
 * Completes the arguments of a slash command, such as the provider id of {@code /provider} or
 * the collection name of {@code /kb index}.
 */
public final class SlashArgumentCompleter implements Completer {

  private final Function<String, List<String>> arguments;

  /**
   * Creates the completer.
   *
   * @param arguments candidates by the words before the argument, such as {@code /provider}
   *     or {@code /kb index}
   */
  public SlashArgumentCompleter(Function<String, List<String>> arguments) {
    this.arguments = arguments;
  }

  @Override
  public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
    List<String> words = line.words();
    if (line.wordIndex() < 1 || !words.get(0).startsWith("/")) {
      return;
    }
    arguments.apply(String.join(" ", words.subList(0, line.wordIndex())))
        .forEach(argument -> candidates.add(new Candidate(argument)));
  }
}
