package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SourceDocument;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.port.out.DocumentSourcePort;
import dev.localllm.harness.application.port.out.SessionTranscriptPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Reads the documents of folders, files and saved sessions (ADR-012, section 4).
 *
 * <p>A folder is walked without following links. Skipped: {@code .git}, {@code node_modules},
 * {@code build}, {@code dist} and {@code target}; what {@code .gitignore} and
 * {@code .harnessignore} of the folder and its subfolders ignore; files that look like secrets;
 * files with other than text extensions; files over {@code harness.knowledge.max-file-bytes};
 * binary files. A single file skips only the last three checks. A session is one document: its
 * questions and answers, without reasoning and tool calls.
 */
@Component
public class FileDocumentSourceAdapter implements DocumentSourcePort {

  static final Set<String> SKIPPED_DIRECTORIES =
      Set.of(".git", "node_modules", "build", "dist", "target");

  static final Set<String> EXTENSIONS = Set.of(
      "md", "markdown", "txt", "adoc", "rst", "org",
      "java", "kt", "kts", "groovy", "gradle", "scala", "py", "js", "jsx", "mjs", "cjs", "ts",
      "tsx", "go", "rs", "c", "h", "cc", "cpp", "hpp", "cs", "swift", "m", "rb", "php", "lua",
      "sh", "bash", "zsh", "sql", "proto", "graphql", "vue", "svelte",
      "json", "jsonl", "yaml", "yml", "toml", "ini", "properties", "xml", "html", "htm", "css",
      "scss", "csv", "tsv");

  static final Set<String> NAMES = Set.of("dockerfile", "makefile", "readme", "license");

  /** Matched against the lower-case file name. */
  private static final List<PathMatcher> SECRETS = List.of(
      ".env*", "*.pem", "*.key", "*.p12", "*.pfx", "*.keystore", "*.jks", "id_rsa*", "id_dsa*",
      "id_ecdsa*", "id_ed25519*", "*credentials*").stream()
      .map(glob -> FileSystems.getDefault().getPathMatcher("glob:" + glob))
      .toList();

  private static final int BINARY_PROBE = 8000;

  private final long maxFileBytes;
  private final SessionTranscriptPort transcriptPort;

  /**
   * Creates the adapter.
   *
   * @param properties size limit of a file
   * @param transcriptPort reads saved sessions
   */
  public FileDocumentSourceAdapter(HarnessProperties properties,
      SessionTranscriptPort transcriptPort) {
    this.maxFileBytes = properties.knowledge().maxFileBytes();
    this.transcriptPort = transcriptPort;
  }

  @Override
  public KnowledgeSource locate(Path path) {
    if (Files.isDirectory(path)) {
      return KnowledgeSource.folder(path);
    }
    if (Files.isRegularFile(path)) {
      return KnowledgeSource.file(path);
    }
    throw new KnowledgeSourceNotFoundException(path.toString());
  }

  @Override
  public List<SourceDocument> documents(KnowledgeSource source) {
    return switch (source.kind()) {
      case FOLDER -> folder(Path.of(source.location()));
      case FILE -> file(Path.of(source.location()));
      case SESSION -> {
        String text = session(source.location());
        yield text.isBlank() ? List.of()
            : List.of(new SourceDocument(source.location(), sha256(bytes(text))));
      }
      case IMPORTED -> List.of();
    };
  }

  @Override
  public String read(KnowledgeSource source, String path) {
    return switch (source.kind()) {
      case FOLDER -> {
        Path root = Path.of(source.location()).normalize();
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root)) {
          throw new IllegalArgumentException(path + " is outside " + root);
        }
        yield text(file);
      }
      case FILE -> text(Path.of(source.location()));
      case SESSION -> session(source.location());
      case IMPORTED -> throw new IllegalArgumentException(path + " exists only in the index");
    };
  }

  private List<SourceDocument> folder(Path root) {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    List<SourceDocument> documents = new ArrayList<>();
    Map<Path, IgnoreRules> rules = new HashMap<>();
    try {
      Files.walkFileTree(root, new SimpleFileVisitor<>() {
        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
          if (!dir.equals(root) && (SKIPPED_DIRECTORIES.contains(dir.getFileName().toString())
              || ignored(rules, root, dir, true))) {
            return FileVisitResult.SKIP_SUBTREE;
          }
          IgnoreRules own = IgnoreRules.read(dir);
          if (!own.isEmpty()) {
            rules.put(dir, own);
          }
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
          if (attrs.isRegularFile() && isText(file) && !ignored(rules, root, file, false)) {
            accepted(file, attrs.size()).ifPresent(sha -> documents.add(
                new SourceDocument(root.relativize(file).toString(), sha)));
          }
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
          return FileVisitResult.CONTINUE;
        }
      });
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot walk " + root, e);
    }
    return documents;
  }

  private List<SourceDocument> file(Path file) {
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    try {
      return accepted(file, Files.size(file))
          .map(sha -> List.of(new SourceDocument(file.getFileName().toString(), sha)))
          .orElse(List.of());
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file, e);
    }
  }

  /** Hash of a file that is not a secret, not too big and not binary. */
  private Optional<String> accepted(Path file, long size) {
    if (isSecret(file) || size > maxFileBytes) {
      return Optional.empty();
    }
    byte[] content;
    try {
      content = Files.readAllBytes(file);
    } catch (IOException e) {
      return Optional.empty();
    }
    for (int i = 0; i < Math.min(content.length, BINARY_PROBE); i++) {
      if (content[i] == 0) {
        return Optional.empty();
      }
    }
    return Optional.of(sha256(content));
  }

  /** The last matching rule of the folder and its subfolders down to the parent wins. */
  private static boolean ignored(Map<Path, IgnoreRules> rules, Path root, Path path,
      boolean directory) {
    Boolean result = null;
    for (Path dir = root; !dir.equals(path); dir = next(dir, path)) {
      IgnoreRules own = rules.get(dir);
      Boolean match = own == null ? null : own.match(dir.relativize(path), directory);
      if (match != null) {
        result = match;
      }
    }
    return Boolean.TRUE.equals(result);
  }

  /** The child of {@code dir} on the way to {@code path}. */
  private static Path next(Path dir, Path path) {
    return dir.resolve(dir.relativize(path).getName(0));
  }

  private static boolean isText(Path file) {
    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
    int dot = name.lastIndexOf('.');
    return dot > 0 ? EXTENSIONS.contains(name.substring(dot + 1)) : NAMES.contains(name);
  }

  private static boolean isSecret(Path file) {
    Path name = Path.of(file.getFileName().toString().toLowerCase(Locale.ROOT));
    return SECRETS.stream().anyMatch(matcher -> matcher.matches(name));
  }

  private String session(String sessionId) {
    StringBuilder text = new StringBuilder();
    for (TranscriptEntry entry : transcriptPort.read(new SessionId(UUID.fromString(sessionId)))) {
      if (entry instanceof TranscriptEntry.Message(ChatMessage message)
          && (message.role() == Role.USER || message.role() == Role.ASSISTANT)
          && !message.content().isBlank()) {
        text.append(message.role() == Role.USER ? "Question:\n" : "Answer:\n")
            .append(message.content().strip())
            .append("\n\n");
      }
    }
    return text.toString();
  }

  private static String text(Path file) {
    try {
      return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file, e);
    }
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is missing", e);
    }
  }
}
