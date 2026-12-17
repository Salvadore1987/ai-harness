package dev.localllm.harness.adapter.ollama.process;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * Lists the model runners among the processes of this machine.
 *
 * <p>Ollama starts one process per loaded model: {@code ollama runner --model ...} or
 * {@code llama-server --model ...}, depending on the engine. Systems that hide the arguments of
 * other processes yield no runners.
 */
@Component
public class RunnerProcessScanner {

  private static final Set<String> EXECUTABLES = Set.of("ollama", "llama-server");
  private static final String MODEL_OPTION = "--model";

  /**
   * Returns the runners alive at the moment.
   *
   * @return model runners, empty if none is found
   */
  public List<RunnerProcess> scan() {
    return ProcessHandle.allProcesses()
        .map(RunnerProcessScanner::toRunner)
        .flatMap(Optional::stream)
        .toList();
  }

  private static Optional<RunnerProcess> toRunner(ProcessHandle process) {
    ProcessHandle.Info info = process.info();
    return info.command().flatMap(command -> info.arguments()
        .flatMap(arguments -> parse(process.pid(), command, arguments)));
  }

  static Optional<RunnerProcess> parse(long pid, String command, String... arguments) {
    Path executable = Path.of(command).getFileName();
    if (executable == null || !EXECUTABLES.contains(executable.toString())) {
      return Optional.empty();
    }
    int option = List.of(arguments).indexOf(MODEL_OPTION);
    if (option < 0 || option + 1 >= arguments.length) {
      return Optional.empty();
    }
    return Optional.of(new RunnerProcess(pid, arguments[option + 1]));
  }
}
