package dev.localllm.harness.adapter.claudecode.fixture;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.ToolServer;
import dev.localllm.harness.application.port.out.ToolServerPort;

/**
 * Records the servers the engine starts; the servers accept no connections.
 */
public final class FakeToolServerPort implements ToolServerPort {

  private final List<Server> servers = new ArrayList<>();

  @Override
  public ToolServer start(List<ToolSpec> tools) {
    Server server = new Server(tools, servers.size() + 1);
    servers.add(server);
    return server;
  }

  /**
   * Servers started so far.
   *
   * @return servers in order
   */
  public List<Server> servers() {
    return List.copyOf(servers);
  }

  /** A recorded server. */
  public static final class Server implements ToolServer {

    private final List<ToolSpec> tools;
    private final int number;
    private int binds;
    private int unbinds;
    private boolean closed;

    private Server(List<ToolSpec> tools, int number) {
      this.tools = List.copyOf(tools);
      this.number = number;
    }

    @Override
    public URI endpoint() {
      return URI.create("http://127.0.0.1:" + (50000 + number) + "/mcp");
    }

    @Override
    public String bearerToken() {
      return "token-" + number;
    }

    @Override
    public void bind(ToolGateway gateway) {
      binds++;
    }

    @Override
    public void unbind() {
      unbinds++;
    }

    @Override
    public void close() {
      closed = true;
    }

    /**
     * Tools the server was started with.
     *
     * @return tools
     */
    public List<ToolSpec> tools() {
      return tools;
    }

    /**
     * Number of turns bound.
     *
     * @return binds
     */
    public int binds() {
      return binds;
    }

    /**
     * Number of turns ended.
     *
     * @return unbinds
     */
    public int unbinds() {
      return unbinds;
    }

    /**
     * Whether the server was closed.
     *
     * @return closed
     */
    public boolean closed() {
      return closed;
    }
  }
}
