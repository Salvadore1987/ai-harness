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
import dev.localllm.harness.infrastructure.out.routing.RoutingApprovalAdapter;
import dev.localllm.harness.infrastructure.out.routing.RoutingTurnOutputAdapter;
import dev.localllm.harness.infrastructure.out.routing.RoutingWorkflowOutputAdapter;

/**
 * {@code harness serve --stdio}: serves the desktop client over stdin and stdout (ADR-007).
 *
 * <p>stdout belongs to the protocol: the messages go straight to the stdout file descriptor and
 * {@link System#out} is redirected to stderr, so a stray print cannot break the stream. Logs keep
 * going to the log file. The turns and the workflow runs are presented as notifications instead
 * of on the terminal.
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
  private final RoutingApprovalAdapter approvals;
  private final RpcApprovalAdapter rpcApprovals;
  private final RoutingWorkflowOutputAdapter workflowOutput;
  private final RpcWorkflowOutputAdapter rpcWorkflowOutput;

  /**
   * Creates the command.
   *
   * @param server serves the client
   * @param turnOutput presentation of the turns, the terminal until routed
   * @param rpcTurnOutput presentation as notifications
   * @param approvals asks the user, at the terminal until routed
   * @param rpcApprovals asks the user of the client
   * @param workflowOutput presentation of the workflow runs, the terminal until routed
   * @param rpcWorkflowOutput presentation of the runs as notifications
   */
  public ServeCommand(RpcServer server, RoutingTurnOutputAdapter turnOutput,
      RpcTurnOutputAdapter rpcTurnOutput, RoutingApprovalAdapter approvals,
      RpcApprovalAdapter rpcApprovals, RoutingWorkflowOutputAdapter workflowOutput,
      RpcWorkflowOutputAdapter rpcWorkflowOutput) {
    this.server = server;
    this.turnOutput = turnOutput;
    this.rpcTurnOutput = rpcTurnOutput;
    this.approvals = approvals;
    this.rpcApprovals = rpcApprovals;
    this.workflowOutput = workflowOutput;
    this.rpcWorkflowOutput = rpcWorkflowOutput;
  }

  @Override
  public Integer call() {
    if (!stdio) {
      return CommandLine.ExitCode.USAGE;
    }
    try (OutputStream protocol = new FileOutputStream(FileDescriptor.out)) {
      System.setOut(System.err);
      turnOutput.route(rpcTurnOutput);
      approvals.route(rpcApprovals);
      workflowOutput.route(rpcWorkflowOutput);
      return server.serve(System.in, protocol);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot close stdout", e);
    }
  }
}
