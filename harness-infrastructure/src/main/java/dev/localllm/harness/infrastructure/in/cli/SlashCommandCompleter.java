package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.function.Supplier;

import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.LineReader;
import org.jline.reader.ParsedLine;

/**
 * Completes slash command names in the first word of the input.
 */
public final class SlashCommandCompleter implements Completer {

  private final Supplier<List<String>> commands;

  /**
   * Creates the completer.
   *
   * @param commands names to offer, read on every completion so new skills appear
   */
  public SlashCommandCompleter(Supplier<List<String>> commands) {
    this.commands = commands;
  }

  @Override
  public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
    if (line.wordIndex() != 0 || !line.word().startsWith("/")) {
      return;
    }
    for (String command : commands.get()) {
      candidates.add(new Candidate(command));
    }
  }
}
