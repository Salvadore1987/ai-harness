package dev.localllm.harness.infrastructure.out.workflow;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.fasterxml.jackson.annotation.Nulls;
import org.jspecify.annotations.Nullable;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.events.Event;
import org.snakeyaml.engine.v2.parser.ParserImpl;
import org.snakeyaml.engine.v2.scanner.StreamReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLParser;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

import dev.localllm.harness.application.exception.WorkflowConflictException;
import dev.localllm.harness.application.model.StoredWorkflow;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.WorkflowCatalogPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFile;
import dev.localllm.harness.infrastructure.out.workflow.mapper.WorkflowFileMapper;

/**
 * Keeps each workflow in its own {@code <name>.yml}: the global ones in
 * {@code <harness home>/workflows}, those of a project in {@code <project>/.harness/workflows}.
 *
 * <p>Reading is strict: a mistyped field, a repeated key or an alias makes the file unreadable
 * with a reason, as it would otherwise be lost without a word when the file is written again.
 * Writing replaces the whole file, its comments included.
 */
@Component
public class YamlWorkflowCatalogAdapter implements WorkflowCatalogPort {

  private static final Logger log = LoggerFactory.getLogger(YamlWorkflowCatalogAdapter.class);
  private static final Path PROJECT_DIRECTORY = Path.of(".harness", "workflows");
  private static final String EXTENSION = ".yml";
  private static final String EMPTY = "файл пуст";
  private static final LoadSettings COMMENTS =
      LoadSettings.builder().setParseComments(true).build();
  private static final YAMLMapper YAML = YAMLMapper.builder()
      .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
      .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
      .enable(EnumFeature.WRITE_ENUMS_TO_LOWERCASE)
      .changeDefaultNullHandling(nulls -> nulls.withContentNulls(Nulls.FAIL))
      .enable(YAMLWriteFeature.MINIMIZE_QUOTES)
      .enable(YAMLWriteFeature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
      .enable(YAMLWriteFeature.LITERAL_BLOCK_STYLE)
      .disable(YAMLWriteFeature.SPLIT_LINES)
      .disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
      .build();

  private final Path globalDirectory;
  private final WorkflowFileMapper mapper;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param mapper converts the content of the files
   */
  public YamlWorkflowCatalogAdapter(HarnessProperties properties, WorkflowFileMapper mapper) {
    this.globalDirectory = properties.workflowsDirectory().toAbsolutePath().normalize();
    this.mapper = mapper;
  }

  @Override
  public List<StoredWorkflow> list(@Nullable Path project) {
    Map<String, StoredWorkflow> byName = new TreeMap<>();
    scan(null).forEach(workflow -> byName.put(workflow.name(), workflow));
    if (project != null) {
      scan(project).forEach(workflow -> byName.put(workflow.name(), workflow));
    }
    return List.copyOf(byName.values());
  }

  @Override
  public Optional<StoredWorkflow> find(WorkflowName name, @Nullable Path project) {
    Path file = file(name, project);
    return Files.isRegularFile(file) ? Optional.of(read(file, project)) : Optional.empty();
  }

  @Override
  public synchronized String save(WorkflowName name, WorkflowDefinition definition,
      @Nullable Path project, @Nullable String revision) {
    // shortcut: two harness processes may still write at once, lock the file if it matters.
    String current = find(name, project).map(StoredWorkflow::revision).orElse(null);
    if (!Objects.equals(current, revision)) {
      throw new WorkflowConflictException(name.value());
    }
    String text = YAML.writeValueAsString(mapper.toFile(definition));
    PrivateFiles.write(file(name, project), text);
    return revision(text.getBytes(StandardCharsets.UTF_8));
  }

  @Override
  public synchronized boolean delete(WorkflowName name, @Nullable Path project) {
    Path file = file(name, project);
    try {
      return Files.deleteIfExists(file);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot delete " + file + ": " + e.getMessage(), e);
    }
  }

  private Path directory(@Nullable Path project) {
    return project == null ? globalDirectory : project.resolve(PROJECT_DIRECTORY);
  }

  private Path file(WorkflowName name, @Nullable Path project) {
    return directory(project).resolve(name.value() + EXTENSION);
  }

  private List<StoredWorkflow> scan(@Nullable Path project) {
    Path directory = directory(project);
    if (!Files.isDirectory(directory)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(directory)) {
      return files.filter(file -> file.getFileName().toString().endsWith(EXTENSION))
          .filter(Files::isRegularFile)
          .map(file -> read(file, project))
          .toList();
    } catch (IOException e) {
      log.warn("Cannot list the workflows in {}: {}", directory, e.getMessage());
      return List.of();
    }
  }

  private StoredWorkflow read(Path file, @Nullable Path project) {
    String fileName = file.getFileName().toString();
    String name = fileName.substring(0, fileName.length() - EXTENSION.length());
    WorkflowScope scope = project == null ? WorkflowScope.GLOBAL : WorkflowScope.PROJECT;
    String revision = "";
    try {
      byte[] content = Files.readAllBytes(file);
      revision = revision(content);
      WorkflowDefinition definition = parse(name, content);
      return new StoredWorkflow(name, scope, definition, null, revision, hasComments(content));
    } catch (IOException e) {
      return new StoredWorkflow(name, scope, null, "файл не прочитан: " + e.getMessage(),
          revision, false);
    } catch (JacksonException | IllegalArgumentException e) {
      return new StoredWorkflow(name, scope, null, reason(e), revision, false);
    }
  }

  private WorkflowDefinition parse(String name, byte[] content) {
    if (!WorkflowName.isValid(name)) {
      throw new IllegalArgumentException(
          "имя файла — до 64 символов: строчные латинские буквы, цифры и дефис");
    }
    checkTokens(content);
    WorkflowFile file = YAML.readValue(content, WorkflowFile.class);
    if (file == null) {
      throw new IllegalArgumentException(EMPTY);
    }
    if (!name.equals(file.name())) {
      throw new IllegalArgumentException("name должен совпадать с именем файла: " + name);
    }
    if (file.nodes() != null) {
      file.nodes().forEach((id, node) -> {
        if (node.type() == null) {
          throw new IllegalArgumentException("у узла " + id + " нет type");
        }
      });
    }
    return mapper.toDefinition(file);
  }

  /** Rejects an empty file and aliases: Jackson reads {@code *name} as the text {@code name}. */
  private static void checkTokens(byte[] content) {
    try (JsonParser parser = YAML.createParser(content)) {
      if (parser.nextToken() == null) {
        throw new IllegalArgumentException(EMPTY);
      }
      do {
        if (parser instanceof YAMLParser yaml && yaml.isCurrentAlias()) {
          throw new IllegalArgumentException("ссылки YAML (*имя) не поддерживаются");
        }
      } while (parser.nextToken() != null);
    }
  }

  /** Comments of the YAML itself: a {@code #} inside a prompt is text, not a comment. */
  private static boolean hasComments(byte[] content) {
    ParserImpl parser = new ParserImpl(COMMENTS,
        new StreamReader(COMMENTS, new String(content, StandardCharsets.UTF_8)));
    while (parser.hasNext()) {
      if (parser.next().getEventId() == Event.ID.Comment) {
        return true;
      }
    }
    return false;
  }

  private static String reason(RuntimeException failure) {
    if (!(failure instanceof JacksonException problem)) {
      return String.valueOf(failure.getMessage());
    }
    String text = problem instanceof UnrecognizedPropertyException unknown
        ? "неизвестное поле " + unknown.getPropertyName() : problem.getOriginalMessage();
    return problem.getLocation() == null || problem.getLocation().getLineNr() < 1
        ? text : "строка " + problem.getLocation().getLineNr() + ": " + text;
  }

  private static String revision(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is missing in the JDK", e);
    }
  }
}
