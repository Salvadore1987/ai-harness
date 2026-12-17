package dev.localllm.harness.infrastructure.in.rpc;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.concurrent.Callable;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;
import dev.localllm.harness.infrastructure.out.routing.RoutingTurnOutputAdapter;

/**
 * {@code harness serve --stdio}: serves the desktop client over stdin and stdout (ADR-007).
 *
 * <p>stdout belongs to the protocol: the messages go straight to the stdout file descriptor and
 * {@link System#out} is redirected to stderr, so a stray print cannot break the stream. Logs keep
 * going to the log file. The turns are presented as notifications instead of on the terminal.
 */
@Component
@Order(3)
@Command(
    name = "serve",
    mixinStandardHelpOptions = true,
    description = "Serve the desktop client: JSON-RPC 2.0 over stdin and stdout, one message "
        + "per line.")
public class ServeCommand implements Callable<Integer>, HarnessSubcommand {

  @Option(names = "--stdio", required = true,
      description = "Use stdin and stdout as the transport (the only one so far).")
  private boolean stdio;

  private final RpcServer server;
  private final RoutingTurnOutputAdapter turnOutput;
  private final RpcTurnOutputAdapter rpcTurnOutput;

  /**
   * Creates the command.
   *
   * @param server serves the client
   * @param turnOutput presentation of the turns, the terminal until routed
   * @param rpcTurnOutput presentation as notifications
   */
  public ServeCommand(RpcServer server, RoutingTurnOutputAdapter turnOutput,
      RpcTurnOutputAdapter rpcTurnOutput) {
    this.server = server;
    this.turnOutput = turnOutput;
    this.rpcTurnOutput = rpcTurnOutput;
  }

  @Override
  public Integer call() {
    if (!stdio) {
      return CommandLine.ExitCode.USAGE;
    }
    try (OutputStream protocol = new FileOutputStream(FileDescriptor.out)) {
      System.setOut(System.err);
      turnOutput.route(rpcTurnOutput);
      return server.serve(System.in, protocol);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot close stdout", e);
    }
  }
}
