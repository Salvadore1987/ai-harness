package dev.localllm.harness.infrastructure.out.provider;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;
import dev.localllm.harness.infrastructure.out.provider.dto.ProvidersFile;
import dev.localllm.harness.infrastructure.out.provider.dto.StoredProvider;
import dev.localllm.harness.infrastructure.out.provider.mapper.ProvidersFileMapper;

/**
 * Stored providers in {@code <HARNESS_HOME>/providers.json}, readable by the user only: the
 * preset of each and the values the user set, never the values of the preset.
 *
 * <p>A change rewrites the file atomically under a lock shared with the other harness processes.
 * An entry that cannot be read, for example one edited by hand into an invalid id, is skipped
 * with a warning but kept in the file. A file that is not JSON reads as empty and is never
 * overwritten: a change then fails instead of losing the providers.
 */
@Component
public class JsonProviderDefinitionAdapter implements ProviderDefinitionPort {

  private static final Logger log = LoggerFactory.getLogger(JsonProviderDefinitionAdapter.class);

  private final Path file;
  private final JsonMapper jsonMapper;
  private final ProvidersFileMapper mapper;
  private final Object monitor = new Object();

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param jsonMapper mapper of the harness files
   * @param mapper converts providers and entries
   */
  public JsonProviderDefinitionAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, ProvidersFileMapper mapper) {
    this.file = properties.providersFile().toAbsolutePath().normalize();
    this.jsonMapper = jsonMapper;
    this.mapper = mapper;
  }

  @Override
  public List<ProviderSettings> findAll() {
    List<StoredProvider> entries;
    synchronized (monitor) {
      try {
        entries = PrivateFiles.locked(file, this::readEntries);
      } catch (IllegalStateException e) {
        log.warn("{}", e.getMessage());
        return List.of();
      }
    }
    List<ProviderSettings> settings = new ArrayList<>(entries.size());
    for (StoredProvider entry : entries) {
      toSettings(entry).ifPresent(settings::add);
    }
    return settings;
  }

  @Override
  public void save(ProviderSettings settings) {
    StoredProvider stored = mapper.toStored(settings);
    change(entries -> {
      int index = indexOf(entries, settings.provider());
      if (index < 0) {
        entries.add(stored);
      } else {
        entries.set(index, stored);
      }
    });
  }

  @Override
  public void delete(ProviderId provider) {
    change(entries -> {
      int index = indexOf(entries, provider);
      if (index >= 0) {
        entries.remove(index);
      }
    });
  }

  private void change(Consumer<List<StoredProvider>> edit) {
    synchronized (monitor) {
      PrivateFiles.locked(file, () -> {
        List<StoredProvider> entries = new ArrayList<>(readEntries());
        edit.accept(entries);
        PrivateFiles.write(file, jsonMapper.writerWithDefaultPrettyPrinter()
            .writeValueAsString(new ProvidersFile(ProvidersFile.CURRENT_VERSION, entries)) + "\n");
        return null;
      });
    }
  }

  private List<StoredProvider> readEntries() {
    Optional<String> text = PrivateFiles.read(file);
    if (text.isEmpty() || text.get().isBlank()) {
      return List.of();
    }
    ProvidersFile content;
    try {
      content = jsonMapper.readValue(text.get(), ProvidersFile.class);
    } catch (JacksonException e) {
      throw new IllegalStateException("Cannot read " + file + ", fix or remove it: "
          + e.getOriginalMessage(), e);
    }
    return content.providers() == null ? List.of() : content.providers();
  }

  private Optional<ProviderSettings> toSettings(StoredProvider entry) {
    try {
      return Optional.of(mapper.toSettings(entry));
    } catch (IllegalArgumentException | NullPointerException e) {
      log.warn("Skipping provider {} in {}: {}", entry.id(), file,
          e.getMessage() == null ? "a required field is missing" : e.getMessage());
      return Optional.empty();
    }
  }

  private static int indexOf(List<StoredProvider> entries, ProviderId provider) {
    for (int i = 0; i < entries.size(); i++) {
      if (provider.value().equals(entries.get(i).id())) {
        return i;
      }
    }
    return -1;
  }
}
