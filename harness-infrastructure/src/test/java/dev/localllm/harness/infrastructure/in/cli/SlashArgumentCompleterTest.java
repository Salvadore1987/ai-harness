package dev.localllm.harness.infrastructure.in.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.jline.reader.Candidate;
import org.jline.reader.ParsedLine;
import org.jline.reader.impl.DefaultParser;
import org.junit.jupiter.api.Test;

class SlashArgumentCompleterTest {

  private final SlashArgumentCompleter completer = new SlashArgumentCompleter(
      command -> "/provider".equals(command) ? List.of("ollama", "work") : List.of());

  @Test
  void complete_SecondWordOfProvider_OffersTheIds() {
    // Arrange
    List<Candidate> candidates = new ArrayList<>();

    // Act
    completer.complete(null, parse("/provider wo"), candidates);

    // Assert
    assertThat(candidates).extracting(Candidate::value).containsExactly("ollama", "work");
  }

  @Test
  void complete_ThirdWord_AsksByTheWordsBeforeIt() {
    // Arrange
    List<Candidate> candidates = new ArrayList<>();
    SlashArgumentCompleter names = new SlashArgumentCompleter(
        command -> "/kb index".equals(command) ? List.of("docs") : List.of());

    // Act
    names.complete(null, parse("/kb index d"), candidates);

    // Assert
    assertThat(candidates).extracting(Candidate::value).containsExactly("docs");
  }

  @Test
  void complete_FirstWordOrOtherText_OffersNothing() {
    // Arrange
    List<Candidate> candidates = new ArrayList<>();

    // Act
    completer.complete(null, parse("/prov"), candidates);
    completer.complete(null, parse("hello wo"), candidates);

    // Assert
    assertThat(candidates).isEmpty();
  }

  private static ParsedLine parse(String line) {
    return new DefaultParser().parse(line, line.length());
  }
}
