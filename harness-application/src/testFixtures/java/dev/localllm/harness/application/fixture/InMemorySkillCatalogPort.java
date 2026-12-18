package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.SkillSource;
import dev.localllm.harness.application.port.out.SkillCatalogPort;
import dev.localllm.harness.application.service.SkillCatalog;

/**
 * Skills kept in memory: global ones and those of one project.
 */
public final class InMemorySkillCatalogPort implements SkillCatalogPort {

  /** Folder of the global skills. */
  public static final Path GLOBAL = Path.of("/harness/skills");

  private final List<Skill> global = new ArrayList<>();
  private final List<Skill> project = new ArrayList<>();
  private @Nullable Path projectDirectory;

  /**
   * Adds a global skill.
   *
   * @param name skill name
   * @param description when to use it
   * @param body instructions
   * @return this port
   */
  public InMemorySkillCatalogPort global(String name, String description, String body) {
    global.add(skill(name, description, body, SkillSource.GLOBAL,
        GLOBAL.resolve(name)));
    return this;
  }

  /**
   * Adds a skill of a project.
   *
   * @param directory project directory
   * @param name skill name
   * @param description when to use it
   * @param body instructions
   * @return this port
   */
  public InMemorySkillCatalogPort project(Path directory, String name, String description,
      String body) {
    projectDirectory = directory;
    project.add(skill(name, description, body, SkillSource.PROJECT,
        directory.resolve(".harness/skills").resolve(name)));
    return this;
  }

  /**
   * A catalog over this port that treats every directory but the chats one as a project.
   *
   * @return the catalog
   */
  public SkillCatalog catalog() {
    return new SkillCatalog(this, new FakeProjectDirectoryPort());
  }

  @Override
  public List<SkillDescriptor> list(@Nullable Path directory) {
    return skills(directory).values().stream().map(Skill::descriptor).toList();
  }

  @Override
  public Optional<Skill> load(String name, @Nullable Path directory) {
    return Optional.ofNullable(skills(directory).get(name));
  }

  private Map<String, Skill> skills(@Nullable Path directory) {
    Map<String, Skill> byName = new TreeMap<>();
    global.forEach(skill -> byName.put(skill.descriptor().name(), skill));
    if (directory != null && directory.equals(projectDirectory)) {
      project.forEach(skill -> byName.put(skill.descriptor().name(), skill));
    }
    return byName;
  }

  private static Skill skill(String name, String description, String body, SkillSource source,
      Path folder) {
    return new Skill(new SkillDescriptor(name, description, source, folder), body,
        List.of("template.md"));
  }
}
