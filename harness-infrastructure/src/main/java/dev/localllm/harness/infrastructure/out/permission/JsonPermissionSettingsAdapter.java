package dev.localllm.harness.infrastructure.out.permission;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;
import dev.localllm.harness.application.port.out.PermissionSettingsPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.infrastructure.out.file.PrivateFiles;

/**
 * Keeps the rules in the {@code permissions} object of {@code .harness/settings.json} and leaves
 * the other fields of the file alone.
 *
 * <p>A file with a mistake allows nothing and is never rewritten; its valid {@code ask} rules
 * still count. The user is told about a mistake once, until the file changes.
 */
@Component
public class JsonPermissionSettingsAdapter implements PermissionSettingsPort {

  private static final Path SETTINGS = Path.of(".harness", "settings.json");
  private static final String PERMISSIONS = "permissions";
  private static final String ALLOW = "allow";
  private static final String ASK = "ask";
  private static final JsonMapper JSON = JsonMapper.builder()
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .build();

  private final TurnOutputPort output;
  /** Last problem shown for a file. */
  private final Map<Path, String> reported = new HashMap<>();

  /**
   * Creates the adapter.
   *
   * @param output shows the problems of the file to the user
   */
  public JsonPermissionSettingsAdapter(TurnOutputPort output) {
    this.output = output;
  }

  @Override
  public synchronized PermissionRules load(Path workingDirectory) {
    Path file = workingDirectory.resolve(SETTINGS);
    Settings settings = read(file);
    String problem = settings.problem();
    if (problem == null) {
      reported.remove(file);
    } else if (!problem.equals(reported.put(file, problem))) {
      output.onWarning(file + ": " + problem + ". Правила allow не действуют, пока файл не "
          + "исправлен");
    }
    return settings.rules();
  }

  @Override
  public synchronized void allow(Path workingDirectory, PermissionRule rule) {
    Path file = workingDirectory.resolve(SETTINGS);
    Settings settings = read(file);
    if (settings.problem() != null) {
      output.onWarning("Правило " + rule + " не сохранено: в " + file + " ошибка");
      return;
    }
    if (settings.rules().allow().contains(rule)) {
      return;
    }
    // shortcut: two harness processes may lose a rule of each other, lock the file if it matters.
    ObjectNode root = settings.root();
    array(object(root, PERMISSIONS), ALLOW).add(rule.toString());
    try {
      // A link keeps pointing to the file it leads to.
      PrivateFiles.write(Files.exists(file) ? file.toRealPath() : file,
          JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n");
    } catch (IOException | UncheckedIOException e) {
      output.onWarning("Правило " + rule + " не сохранено: " + e.getMessage());
    }
  }

  private static Settings read(Path file) {
    JsonNode root;
    try {
      Optional<String> text = PrivateFiles.read(file);
      if (text.isEmpty()) {
        return new Settings(JSON.createObjectNode(), PermissionRules.NONE,
            Files.exists(file) ? "это не файл" : null);
      }
      root = JSON.readTree(text.get());
    } catch (JacksonException e) {
      return broken("это не JSON: " + e.getOriginalMessage());
    } catch (UncheckedIOException e) {
      return broken("файл не прочитан");
    }
    if (!(root instanceof ObjectNode object)) {
      return broken("нужен объект JSON");
    }
    JsonNode permissions = object.path(PERMISSIONS);
    if (!permissions.isMissingNode() && !permissions.isObject()) {
      return broken(PERMISSIONS + " должен быть объектом");
    }
    List<String> problems = new ArrayList<>();
    List<PermissionRule> allow = rules(permissions, ALLOW, problems);
    List<PermissionRule> ask = rules(permissions, ASK, problems);
    return problems.isEmpty()
        ? new Settings(object, new PermissionRules(allow, ask), null)
        : new Settings(object, new PermissionRules(List.of(), ask), String.join("; ", problems));
  }

  private static Settings broken(String problem) {
    return new Settings(JSON.createObjectNode(), PermissionRules.NONE, problem);
  }

  private static List<PermissionRule> rules(JsonNode permissions, String name,
      List<String> problems) {
    JsonNode entries = permissions.path(name);
    if (entries.isMissingNode()) {
      return List.of();
    }
    if (!entries.isArray()) {
      problems.add(name + " должен быть списком");
      return List.of();
    }
    List<PermissionRule> rules = new ArrayList<>();
    for (JsonNode entry : entries) {
      try {
        rules.add(PermissionRule.parse(entry.isString() ? entry.asString() : ""));
      } catch (IllegalArgumentException e) {
        problems.add("неверное правило " + entry + " в " + name);
      }
    }
    return rules;
  }

  private static ObjectNode object(ObjectNode parent, String name) {
    return parent.get(name) instanceof ObjectNode existing ? existing : parent.putObject(name);
  }

  private static ArrayNode array(ObjectNode parent, String name) {
    return parent.get(name) instanceof ArrayNode existing ? existing : parent.putArray(name);
  }

  /** The file, the rules in it and what is wrong with it. */
  private record Settings(ObjectNode root, PermissionRules rules, @Nullable String problem) {
  }
}
