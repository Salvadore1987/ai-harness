package dev.localllm.harness.adapter.ollama.process;

import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;

/**
 * Finds the process that serves a loaded model; the Ollama API does not report it.
 *
 * <p>A runner is started either with the model tag or with the path of the weights, whose digest
 * is taken from the Modelfile in {@code /api/show}. The identifier is informational, so a failed
 * lookup is logged and leaves it unknown.
 */
@Component
public class RunnerPidResolver {

  private static final Logger log = LoggerFactory.getLogger(RunnerPidResolver.class);

  private static final Set<String> LOCAL_HOSTS =
      Set.of("localhost", "127.0.0.1", "0.0.0.0", "[::1]");
  private static final Pattern WEIGHTS =
      Pattern.compile("^FROM .*(sha256-[0-9a-f]{64})\\s*$", Pattern.MULTILINE);

  private final RunnerProcessScanner scanner;
  private final OllamaApi ollamaApi;
  private final boolean localServer;

  /**
   * Creates the resolver.
   *
   * @param scanner model runners of this machine
   * @param ollamaApi Ollama REST client
   * @param properties Ollama settings with the server address
   */
  public RunnerPidResolver(
      RunnerProcessScanner scanner, OllamaApi ollamaApi, OllamaProperties properties) {
    this.scanner = scanner;
    this.ollamaApi = ollamaApi;
    this.localServer = isLocal(properties.ollamaBaseUrl());
  }

  /**
   * Returns the runners that may serve the models of the configured server.
   *
   * @return local runners; empty if the server runs on another machine
   */
  public List<RunnerProcess> runners() {
    return localServer ? scanner.scan() : List.of();
  }

  /**
   * Finds the process of a loaded model.
   *
   * @param model model tag
   * @param runners runners to choose from, see {@link #runners()}
   * @return process identifier; {@code null} if no runner or more than one matches
   */
  public @Nullable Long resolve(String model, List<RunnerProcess> runners) {
    if (runners.isEmpty()) {
      return null;
    }
    List<RunnerProcess> matching = runners.stream()
        .filter(runner -> runner.model().equals(model))
        .toList();
    if (matching.isEmpty()) {
      Set<String> digests = weightDigests(model);
      matching = runners.stream()
          .filter(runner -> digests.stream().anyMatch(runner.model()::endsWith))
          .toList();
    }
    return matching.size() == 1 ? matching.getFirst().pid() : null;
  }

  private Set<String> weightDigests(String model) {
    try {
      String modelfile = ollamaApi.showModel(new OllamaApi.ShowModelRequest(model)).modelfile();
      return modelfile == null ? Set.of() : WEIGHTS.matcher(modelfile).results()
          .map(match -> match.group(1))
          .collect(Collectors.toUnmodifiableSet());
    } catch (RuntimeException e) {
      log.warn("Process of model {} is unknown: {}", model, e.getMessage());
      return Set.of();
    }
  }

  private static boolean isLocal(String baseUrl) {
    String host = URI.create(baseUrl).getHost();
    return host != null && LOCAL_HOSTS.contains(host);
  }
}
