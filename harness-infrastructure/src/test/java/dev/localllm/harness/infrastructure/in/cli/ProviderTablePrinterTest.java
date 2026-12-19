package dev.localllm.harness.infrastructure.in.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;

import org.junit.jupiter.api.Test;

class ProviderTablePrinterTest {

  @Test
  void print_DefinitionsWithSummaries_ShowsKindModelMaskedKeySourceAndStatus() {
    // Arrange
    StringWriter output = new StringWriter();

    // Act
    new ProviderTablePrinter().print(new PrintWriter(output),
        List.of(ProviderCliFixtures.ollama(), ProviderCliFixtures.work()),
        ProviderCliFixtures.summaries(), ProviderCliFixtures.OLLAMA);

    // Assert
    assertThat(output.toString())
        .containsPattern("ID +ВИД +МОДЕЛЬ +КЛЮЧ +ИСТОЧНИК +СТАТУС")
        .containsPattern("\\* +ollama +ollama +qwen3\\.5:27b +— +окружение +доступен")
        .containsPattern("work-deepseek +openai +deepseek-v4-pro +••••1234 +сохранён +недоступен");
  }
}
