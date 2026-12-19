package dev.localllm.harness.application.service;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.KnowledgeChunk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextChunkerTest {

  private final TextChunker chunker = new TextChunker();

  @Test
  void chunk_Markdown_CutsAtHeadingsWithTitles() {
    // Arrange
    String text = """
        Intro line
        # Install
        Run gradle.
        ## Native
        Build the image.
        """;

    // Act
    List<KnowledgeChunk> chunks = chunker.chunk("docs/README.md", text, ChunkingPolicy.DEFAULT);

    // Assert
    assertThat(chunks).containsExactly(
        new KnowledgeChunk("docs/README.md", "Intro line", 1, 1, null),
        new KnowledgeChunk("docs/README.md", "# Install\nRun gradle.", 2, 3, "Install"),
        new KnowledgeChunk("docs/README.md", "## Native\nBuild the image.", 4, 5, "Native"));
  }

  @Test
  void chunk_HeadingInsideCodeFence_IsNotASection() {
    // Arrange
    String text = "# Shell\n```\n# a comment\necho hi\n```\n";

    // Act
    List<KnowledgeChunk> chunks = chunker.chunk("a.MD", text, ChunkingPolicy.DEFAULT);

    // Assert
    assertThat(chunks).singleElement()
        .satisfies(chunk -> {
          assertThat(chunk.title()).isEqualTo("Shell");
          assertThat(chunk.endLine()).isEqualTo(5);
        });
  }

  @Test
  void chunk_LongCode_WindowsOverlapAndCoverEveryLine() {
    // Arrange
    String text = IntStream.rangeClosed(1, 100)
        .mapToObj(number -> String.format("line %03d", number))
        .collect(Collectors.joining("\n"));
    ChunkingPolicy policy = new ChunkingPolicy(90, 20);

    // Act
    List<KnowledgeChunk> chunks = chunker.chunk("src/Main.java", text, policy);

    // Assert
    assertThat(chunks).allSatisfy(chunk -> {
      assertThat(chunk.text().length()).isLessThanOrEqualTo(90);
      assertThat(chunk.title()).isNull();
    });
    assertThat(chunks.getFirst().startLine()).isEqualTo(1);
    assertThat(chunks.getFirst().endLine()).isEqualTo(10);
    assertThat(chunks.get(1).startLine()).isEqualTo(9);
    assertThat(chunks.getLast().endLine()).isEqualTo(100);
    for (int index = 1; index < chunks.size(); index++) {
      assertThat(chunks.get(index).startLine())
          .isLessThanOrEqualTo(chunks.get(index - 1).endLine())
          .isGreaterThan(chunks.get(index - 1).startLine());
    }
  }

  @Test
  void chunk_LineLongerThanChunk_IsCut() {
    // Arrange
    String text = "x".repeat(250);

    // Act
    List<KnowledgeChunk> chunks = chunker.chunk("min.json", text, new ChunkingPolicy(100, 10));

    // Assert
    assertThat(chunks).hasSize(3)
        .allSatisfy(chunk -> {
          assertThat(chunk.text().length()).isLessThanOrEqualTo(100);
          assertThat(chunk.startLine()).isEqualTo(1);
        });
  }

  @Test
  void chunk_BlankDocument_HasNoChunks() {
    // Act
    List<KnowledgeChunk> chunks = chunker.chunk("empty.txt", " \n\n", ChunkingPolicy.DEFAULT);

    // Assert
    assertThat(chunks).isEmpty();
  }

  @Test
  void policy_OverlapNotBelowSize_Throws() {
    // Act & Assert
    assertThatThrownBy(() -> new ChunkingPolicy(100, 100))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
