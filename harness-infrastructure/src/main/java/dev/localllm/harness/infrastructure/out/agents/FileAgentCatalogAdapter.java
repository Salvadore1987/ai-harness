package dev.localllm.harness.infrastructure.out.agents;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.AgentConflictException;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentFile;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.AgentCatalogPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;

/**
 * Keeps each agent in its own {@code <name>.md}: the global ones in
 * {@code <harness home>/agents}, those of a project in {@code <project>/.harness/agents}.
 */
@Component
public class FileAgentCatalogAdapter implements AgentCatalogPort {

  private static final Logger log = LoggerFactory.getLogger(FileAgentCatalogAdapter.class);
  private static final Path PROJECT_DIRECTORY = Path.of(".harness", "agents");
  private static final String EXTENSION = ".md";

  private final Path globalDirectory;
  private final AgentFileParser parser;
  private final AgentFileWriter writer;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param parser reads an agent file
   * @param writer builds an agent file
   */
  public FileAgentCatalogAdapter(HarnessProperties properties, AgentFileParser parser,
      AgentFileWriter writer) {
    this.globalDirectory = properties.agentsDirectory().toAbsolutePath().normalize();
    this.parser = parser;
    this.writer = writer;
  }

  @Override
  public List<StoredAgent> list(@Nullable Path project) {
    List<StoredAgent> agents = new ArrayList<>(scan(null));
    if (project != null) {
      agents.addAll(scan(project));
    }
    agents.sort(Comparator.comparing(StoredAgent::name)
        .thenComparing(StoredAgent::scope, Comparator.reverseOrder()));
    return List.copyOf(agents);
  }

  @Override
  public Optional<StoredAgent> find(AgentName name, @Nullable Path project) {
    Path file = file(name, project);
    return Files.isRegularFile(file) ? Optional.of(read(file, project)) : Optional.empty();
  }

  @Override
  public AgentFile preview(AgentDefinition definition, @Nullable Path project) {
    return new AgentFile(file(new AgentName(definition.name()), project),
        writer.write(definition));
  }

  @Override
  public synchronized String save(AgentDefinition definition, @Nullable Path project,
      @Nullable String revision) {
    // shortcut: two harness processes may still write at once, lock the file if it matters.
    AgentName name = new AgentName(definition.name());
    String current = find(name, project).map(StoredAgent::revision).orElse(null);
    if (!Objects.equals(current, revision)) {
      throw new AgentConflictException(name.value());
    }
    String text = writer.write(definition);
    PrivateFiles.write(file(name, project), text);
    return PrivateFiles.revision(text.getBytes(StandardCharsets.UTF_8));
  }

  @Override
  public synchronized boolean delete(AgentName name, @Nullable Path project) {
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

  private Path file(AgentName name, @Nullable Path project) {
    return directory(project).resolve(name.value() + EXTENSION);
  }

  private List<StoredAgent> scan(@Nullable Path project) {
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
      log.warn("Cannot list the agents in {}: {}", directory, e.getMessage());
      return List.of();
    }
  }

  private StoredAgent read(Path path, @Nullable Path project) {
    Path file = path.toAbsolutePath();
    String fileName = file.getFileName().toString();
    String name = fileName.substring(0, fileName.length() - EXTENSION.length());
    WorkflowScope scope = project == null ? WorkflowScope.GLOBAL : WorkflowScope.PROJECT;
    String revision = "";
    try {
      byte[] content = Files.readAllBytes(file);
      revision = PrivateFiles.revision(content);
      // Fails on bytes that are not UTF-8: saving would replace them.
      String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content))
          .toString();
      AgentDefinition definition = parser.parse(text);
      if (!name.equals(definition.name())) {
        throw new IllegalArgumentException("name должен совпадать с именем файла: " + name);
      }
      return new StoredAgent(name, scope, file, definition, null, revision);
    } catch (IOException e) {
      return new StoredAgent(name, scope, file, null,
          "файл не прочитан: " + e.getMessage(), revision);
    } catch (IllegalArgumentException e) {
      return new StoredAgent(name, scope, file, null, String.valueOf(e.getMessage()), revision);
    }
  }
}
