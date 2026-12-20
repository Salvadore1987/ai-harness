package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SourceDocument;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.infrastructure.TestProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileDocumentSourceAdapterTest {

  @TempDir
  private Path home;
  @TempDir
  private Path root;
  private final InMemorySessionTranscriptPort transcripts =
      new InMemorySessionTranscriptPort(new InMemoryConversationPort());

  @Test
  void documents_Folder_SkipsIgnoredSecretBinaryLargeAndUnknownFiles() throws IOException {
    // Arrange
    write("README.md", "# Readme");
    write("src/App.java", "class App {}");
    write("src/generated/Gen.java", "class Gen {}");
    write("src/generated/Keep.java", "class Keep {}");
    write("logs/app.txt", "log");
    write("notes/draft.txt", "draft");
    write(".gitignore", "logs/\n*.tmp\nsrc/generated/\n");
    write("notes/.harnessignore", "draft.txt\n");
    write("cache.tmp", "tmp");
    write(".env", "TOKEN=1");
    write(".env.local", "TOKEN=2");
    write("certs/server.pem", "-----BEGIN-----");
    write("aws-credentials.json", "{}");
    write("node_modules/lib/index.js", "x");
    write("build/out.txt", "x");
    write(".git/config", "x");
    write("image.png", "png");
    Files.write(root.resolve("data.json"), new byte[] {'{', 0, '}'});
    write("big.txt", "x".repeat(2048));

    // Act
    List<SourceDocument> documents = adapter(1024).documents(KnowledgeSource.folder(root));

    // Assert
    assertThat(documents).extracting(SourceDocument::path)
        .containsExactlyInAnyOrder("README.md", "src/App.java");
  }

  @Test
  void documents_NegatedRule_ReincludesAFile() throws IOException {
    // Arrange
    write(".gitignore", "*.txt\n!keep.txt\n");
    write("drop.txt", "drop");
    write("keep.txt", "keep");

    // Act
    List<SourceDocument> documents = adapter(1024).documents(KnowledgeSource.folder(root));

    // Assert
    assertThat(documents).extracting(SourceDocument::path).containsExactly("keep.txt");
  }

  @Test
  void documents_ChangedFile_ChangesItsHash() throws IOException {
    // Arrange
    write("a.md", "before");
    FileDocumentSourceAdapter adapter = adapter(1024);
    String before = adapter.documents(KnowledgeSource.folder(root)).getFirst().sha256();
    write("a.md", "after");

    // Act
    String after = adapter.documents(KnowledgeSource.folder(root)).getFirst().sha256();

    // Assert
    assertThat(after).isNotEqualTo(before).hasSize(64);
  }

  @Test
  void read_FolderDocument_ReturnsItsText() throws IOException {
    // Arrange
    write("docs/a.md", "# Привет");
    KnowledgeSource source = KnowledgeSource.folder(root);

    // Act
    String text = adapter(1024).read(source, "docs/a.md");

    // Assert
    assertThat(text).isEqualTo("# Привет");
    assertThatThrownBy(() -> adapter(1024).read(source, "../outside.md"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void documents_SecretFileSource_IsSkipped() throws IOException {
    // Arrange
    write(".env", "TOKEN=1");
    write("notes.md", "notes");
    FileDocumentSourceAdapter adapter = adapter(1024);

    // Act & Assert
    assertThat(adapter.documents(KnowledgeSource.file(root.resolve(".env")))).isEmpty();
    assertThat(adapter.documents(KnowledgeSource.file(root.resolve("notes.md"))))
        .extracting(SourceDocument::path).containsExactly("notes.md");
  }

  @Test
  void locate_FolderFileAndMissingPath_TellsThemApart() throws IOException {
    // Arrange
    write("a.md", "a");
    FileDocumentSourceAdapter adapter = adapter(1024);

    // Act & Assert
    assertThat(adapter.locate(root).kind()).isEqualTo(KnowledgeSourceKind.FOLDER);
    assertThat(adapter.locate(root.resolve("a.md")).kind()).isEqualTo(KnowledgeSourceKind.FILE);
    assertThatThrownBy(() -> adapter.locate(root.resolve("missing")))
        .isInstanceOf(KnowledgeSourceNotFoundException.class);
  }

  @Test
  void read_Session_KeepsQuestionsAndAnswersOnly() {
    // Arrange
    SessionId sessionId = SessionId.newId();
    transcripts.add(sessionId, new TranscriptEntry.Message(new ChatMessage(Role.USER, "What?")));
    transcripts.add(sessionId, new TranscriptEntry.Thinking("hmm"));
    transcripts.add(sessionId, new TranscriptEntry.Message(
        new ChatMessage(Role.TOOL_RESULT, "tool output")));
    transcripts.add(sessionId,
        new TranscriptEntry.Message(new ChatMessage(Role.ASSISTANT, "That.")));
    KnowledgeSource source = KnowledgeSource.session(sessionId);
    FileDocumentSourceAdapter adapter = adapter(1024);

    // Act
    String text = adapter.read(source, sessionId.toString());

    // Assert
    assertThat(text).isEqualTo("Question:\nWhat?\n\nAnswer:\nThat.\n\n");
    assertThat(adapter.documents(source)).extracting(SourceDocument::path)
        .containsExactly(sessionId.toString());
  }

  private FileDocumentSourceAdapter adapter(long maxFileBytes) {
    return new FileDocumentSourceAdapter(TestProperties.create(home, false, maxFileBytes),
        transcripts);
  }

  private void write(String path, String text) throws IOException {
    Path file = root.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text, StandardCharsets.UTF_8);
  }
}
