package dev.localllm.harness.infrastructure.out.skills;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.SkillSource;
import dev.localllm.harness.application.port.out.SkillCatalogPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;

/**
 * Reads skills in the Claude Code format: one folder per skill with a {@code SKILL.md} that
 * starts with a YAML frontmatter ({@code name}, {@code description}) followed by the
 * instructions.
 *
 * <p>Global skills live in {@code <harness home>/skills}, project skills in
 * {@code <project>/.harness/skills}; a project skill wins over a global one with the same name.
 * The folders are scanned on every call, a {@code SKILL.md} is parsed again only when its time
 * of change differs. A skill that cannot be read or has an invalid frontmatter is skipped and
 * logged.
 */
@Component
public class FileSkillCatalogAdapter implements SkillCatalogPort {

  /** Name of the instructions file in a skill folder. */
  public static final String FILE_NAME = "SKILL.md";

  /** Folder of the project skills, relative to the project. */
  public static final Path PROJECT_DIRECTORY = Path.of(".harness", "skills");

  private static final Logger log = LoggerFactory.getLogger(FileSkillCatalogAdapter.class);
  private static final Pattern NAME = Pattern.compile("[a-z0-9-]{1,64}");
  private static final int MAX_DESCRIPTION = 1024;
  private static final int MAX_FILES = 200;
  private static final int MAX_DEPTH = 4;

  private final Path globalDirectory;
  private final SkillFileParser parser;
  private final Map<Path, Cached> cache = new ConcurrentHashMap<>();

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the home directory
   * @param parser reads a {@code SKILL.md}
   */
  public FileSkillCatalogAdapter(HarnessProperties properties, SkillFileParser parser) {
    this.globalDirectory = properties.skillsDirectory().toAbsolutePath().normalize();
    this.parser = parser;
  }

  @Override
  public List<SkillDescriptor> list(@Nullable Path project) {
    Map<String, SkillDescriptor> byName = new TreeMap<>();
    scan(globalDirectory, SkillSource.GLOBAL).forEach(skill -> byName.put(skill.name(), skill));
    if (project != null) {
      scan(project.resolve(PROJECT_DIRECTORY), SkillSource.PROJECT)
          .forEach(skill -> byName.put(skill.name(), skill));
    }
    return List.copyOf(byName.values());
  }

  @Override
  public Optional<Skill> load(String name, @Nullable Path project) {
    return list(project).stream()
        .filter(skill -> skill.name().equals(name))
        .findFirst()
        .flatMap(this::read);
  }

  private List<SkillDescriptor> scan(Path root, SkillSource source) {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    List<SkillDescriptor> skills = new ArrayList<>();
    try (Stream<Path> folders = Files.list(root)) {
      for (Path folder : folders.sorted().toList()) {
        Path file = folder.resolve(FILE_NAME);
        if (Files.isRegularFile(file)) {
          descriptor(folder, source).ifPresent(skill -> {
            if (skills.stream().anyMatch(other -> other.name().equals(skill.name()))) {
              log.warn("Skill {} is skipped: the name {} is taken in {}", file, skill.name(),
                  root);
            } else {
              skills.add(skill);
            }
          });
        }
      }
    } catch (IOException e) {
      log.warn("Cannot list the skills in {}: {}", root, e.getMessage());
    }
    return skills;
  }

  private Optional<SkillDescriptor> descriptor(Path folder, SkillSource source) {
    Path file = folder.resolve(FILE_NAME);
    try {
      FileTime modified = Files.getLastModifiedTime(file);
      Cached cached = cache.get(file);
      if (cached != null && cached.modified().equals(modified) && cached.source() == source) {
        return Optional.ofNullable(cached.descriptor());
      }
      SkillDescriptor descriptor = parse(folder, source);
      cache.put(file, new Cached(modified, source, descriptor));
      return Optional.ofNullable(descriptor);
    } catch (IOException e) {
      log.warn("Cannot read the skill {}: {}", file, e.getMessage());
      return Optional.empty();
    }
  }

  private @Nullable SkillDescriptor parse(Path folder, SkillSource source) throws IOException {
    Path file = folder.resolve(FILE_NAME);
    SkillFile parsed;
    try {
      parsed = parser.parse(Files.readString(file, StandardCharsets.UTF_8));
    } catch (IllegalArgumentException e) {
      log.warn("Skill {} is skipped: {}", file, e.getMessage());
      return null;
    }
    String problem = problem(parsed);
    if (problem != null) {
      log.warn("Skill {} is skipped: {}", file, problem);
      return null;
    }
    return new SkillDescriptor(String.valueOf(parsed.name()),
        String.valueOf(parsed.description()).strip(), source, folder);
  }

  private static @Nullable String problem(SkillFile parsed) {
    String name = parsed.name();
    String description = parsed.description();
    if (name == null || !NAME.matcher(name).matches()) {
      return "name must be 1 to 64 characters a-z, 0-9 or -, not " + name;
    }
    if (description == null || description.isBlank()) {
      return "description is missing";
    }
    if (description.length() > MAX_DESCRIPTION) {
      return "description is longer than " + MAX_DESCRIPTION + " characters";
    }
    return null;
  }

  private Optional<Skill> read(SkillDescriptor descriptor) {
    Path file = descriptor.directory().resolve(FILE_NAME);
    try {
      String body = parser.parse(Files.readString(file, StandardCharsets.UTF_8)).body();
      return Optional.of(new Skill(descriptor, body, files(descriptor.directory())));
    } catch (IOException | IllegalArgumentException e) {
      log.warn("Cannot read the skill {}: {}", file, e.getMessage());
      return Optional.empty();
    }
  }

  private static List<String> files(Path directory) throws IOException {
    Path main = directory.resolve(FILE_NAME);
    try (Stream<Path> paths = Files.walk(directory, MAX_DEPTH)) {
      return paths.filter(Files::isRegularFile)
          .filter(path -> !path.equals(main))
          .map(path -> directory.relativize(path).toString())
          .sorted()
          .limit(MAX_FILES)
          .toList();
    }
  }

  private record Cached(FileTime modified, SkillSource source,
      @Nullable SkillDescriptor descriptor) {
  }
}
