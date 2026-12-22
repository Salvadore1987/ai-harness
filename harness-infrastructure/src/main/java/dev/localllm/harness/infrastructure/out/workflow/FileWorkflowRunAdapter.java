package dev.localllm.harness.infrastructure.out.workflow;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.WorkflowRunPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunEventLine;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFile;
import dev.localllm.harness.infrastructure.out.workflow.mapper.WorkflowRunFileMapper;

/**
 * Keeps each run in {@code <HARNESS_HOME>/workflow-runs/<id>}: the snapshot in {@code run.json},
 * the feed in {@code events.jsonl} and the lock of the process that leads the run in
 * {@code run.lock}. The system frees the lock of a lost process.
 */
@Component
public class FileWorkflowRunAdapter implements WorkflowRunPort {

  private static final Logger log = LoggerFactory.getLogger(FileWorkflowRunAdapter.class);
  private static final String SNAPSHOT = "run.json";
  private static final String EVENTS = "events.jsonl";
  private static final String LOCK = "run.lock";

  private final Path root;
  private final JsonMapper jsonMapper;
  private final WorkflowRunFileMapper mapper;
  /**
   * Runs this process has locked. Their lock file must not be opened again: on POSIX closing any
   * channel of a file frees all locks the process has on it.
   */
  private final Set<WorkflowRunId> locked = new HashSet<>();

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param jsonMapper mapper of the harness files
   * @param mapper converts runs and files
   */
  public FileWorkflowRunAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, WorkflowRunFileMapper mapper) {
    this.root = properties.workflowRunsDirectory().toAbsolutePath().normalize();
    this.jsonMapper = jsonMapper;
    this.mapper = mapper;
  }

  @Override
  public Lock lock(WorkflowRunId id) {
    return tryLock(id).orElseThrow(() -> new WorkflowRunBusyException(id));
  }

  @Override
  public void save(WorkflowRun run) {
    PrivateFiles.write(file(run.id(), SNAPSHOT), jsonMapper.writerWithDefaultPrettyPrinter()
        .writeValueAsString(mapper.toFile(run)));
  }

  @Override
  public Optional<WorkflowRun> find(WorkflowRunId id) {
    return read(id).map(run -> run.status() != WorkflowRunStatus.RUNNING || isLocked(id) ? run
        // The process may have ended the run between the two checks.
        : read(id).filter(again -> again.status() != WorkflowRunStatus.RUNNING)
            .orElseGet(() -> run.withStatus(WorkflowRunStatus.INTERRUPTED, null)));
  }

  private Optional<WorkflowRun> read(WorkflowRunId id) {
    try {
      return PrivateFiles.read(file(id, SNAPSHOT))
          .map(text -> mapper.toRun(jsonMapper.readValue(text, WorkflowRunFile.class)));
    } catch (JacksonException | IllegalArgumentException | NullPointerException e) {
      log.warn("Skipping workflow run {}: {}", id, e.getMessage());
      return Optional.empty();
    }
  }

  @Override
  public List<WorkflowRun> list() {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> folders = Files.list(root)) {
      // UUIDv7 ids sort in creation order.
      return folders.map(folder -> folder.getFileName().toString())
          .sorted(Comparator.reverseOrder())
          .flatMap(name -> id(name).stream())
          .flatMap(id -> find(id).stream())
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot list " + root + ": " + e.getMessage(), e);
    }
  }

  private static Optional<WorkflowRunId> id(String folder) {
    try {
      return Optional.of(new WorkflowRunId(UUID.fromString(folder)));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  @Override
  public synchronized void append(WorkflowRunId id, NodeEvent event) {
    Path file = file(id, EVENTS);
    if (!Files.exists(file)) {
      PrivateFiles.write(file, "");
    }
    try {
      // The break in front keeps the event apart from a line a lost process did not finish.
      Files.writeString(file, "\n" + jsonMapper.writeValueAsString(mapper.toLine(event)),
          StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
    }
  }

  @Override
  public List<NodeEvent> events(WorkflowRunId id) {
    Path file = file(id, EVENTS);
    if (!Files.exists(file)) {
      return List.of();
    }
    List<NodeEvent> events = new ArrayList<>();
    try {
      // Decoded leniently: a lost process may have cut a character in half.
      new String(Files.readAllBytes(file), StandardCharsets.UTF_8).lines()
          .filter(line -> !line.isBlank()).forEach(line -> readEvent(id, line, events));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
    return events;
  }

  private void readEvent(WorkflowRunId id, String line, List<NodeEvent> events) {
    try {
      events.add(mapper.toEvent(jsonMapper.readValue(line, WorkflowRunEventLine.class)));
    } catch (JacksonException e) {
      log.warn("Skipping an event of workflow run {}: {}", id, e.getOriginalMessage());
    }
  }

  @Override
  public boolean delete(WorkflowRunId id) {
    if (!Files.isDirectory(folder(id))) {
      return false;
    }
    try (Lock _ = lock(id)) {
      Files.deleteIfExists(file(id, SNAPSHOT));
      Files.deleteIfExists(file(id, EVENTS));
      Files.deleteIfExists(file(id, LOCK));
      Files.deleteIfExists(folder(id));
      return true;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot delete run " + id + ": " + e.getMessage(), e);
    }
  }

  private boolean isLocked(WorkflowRunId id) {
    Optional<Lock> lock = tryLock(id);
    lock.ifPresent(Lock::close);
    return lock.isEmpty();
  }

  @SuppressWarnings("PMD.CloseResource") // the lock closes the channel
  private synchronized Optional<Lock> tryLock(WorkflowRunId id) {
    if (locked.contains(id)) {
      return Optional.empty();
    }
    Path file = file(id, LOCK);
    try {
      Files.createDirectories(folder(id));
      FileChannel channel = FileChannel.open(file,
          StandardOpenOption.CREATE, StandardOpenOption.WRITE);
      if (channel.tryLock() == null) {
        channel.close();
        return Optional.empty();
      }
      locked.add(id);
      return Optional.of(() -> unlock(id, channel));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot lock " + file + ": " + e.getMessage(), e);
    }
  }

  private synchronized void unlock(WorkflowRunId id, FileChannel channel) {
    try {
      channel.close();
    } catch (IOException e) {
      log.warn("Cannot unlock workflow run {}: {}", id, e.getMessage());
    } finally {
      locked.remove(id);
    }
  }

  private Path folder(WorkflowRunId id) {
    return root.resolve(id.toString());
  }

  private Path file(WorkflowRunId id, String name) {
    return folder(id).resolve(name);
  }
}
