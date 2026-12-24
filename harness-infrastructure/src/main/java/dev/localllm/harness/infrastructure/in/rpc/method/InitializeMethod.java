package dev.localllm.harness.infrastructure.in.rpc.method;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.config.HarnessVersion;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMcpStatusListener;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocol;
import dev.localllm.harness.infrastructure.in.rpc.RpcProtocolException;
import dev.localllm.harness.infrastructure.in.rpc.dto.InitializeParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.out.mcp.McpStartupReporter;

/**
 * {@code initialize}: agrees on the protocol version and reports the providers and the
 * conversation state.
 *
 * <p>The first call selects the provider the harness starts with ({@code harness.provider}) and
 * its default model; it does not fail when that provider is unavailable, the client shows it.
 * After its answer the MCP startup goes to the client: the states known so far, then every
 * change, as {@code mcp.status} notifications.
 */
@Component
public class InitializeMethod implements RpcMethod {

  private static final Logger log = LoggerFactory.getLogger(InitializeMethod.class);

  private final ListProvidersQuery listProvidersQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;
  private final HarnessProperties properties;
  private final McpStartupReporter mcpReporter;
  private final RpcMcpStatusListener mcpListener;
  private final AtomicBoolean mcpAttached = new AtomicBoolean();

  /**
   * Creates the method.
   *
   * @param listProvidersQuery providers with their availability
   * @param connection connection state
   * @param mapper converts application results
   * @param properties provider the harness starts with
   * @param mcpReporter MCP startup events
   * @param mcpListener sends them to the client
   */
  public InitializeMethod(
      ListProvidersQuery listProvidersQuery,
      RpcConnection connection,
      RpcMapper mapper,
      HarnessProperties properties,
      McpStartupReporter mcpReporter,
      RpcMcpStatusListener mcpListener) {
    this.listProvidersQuery = listProvidersQuery;
    this.connection = connection;
    this.mapper = mapper;
    this.properties = properties;
    this.mcpReporter = mcpReporter;
    this.mcpListener = mcpListener;
  }

  @Override
  public String name() {
    return "initialize";
  }

  @Override
  public boolean requiresInitialization() {
    return false;
  }

  @Override
  public boolean runsOnReader() {
    return true;
  }

  @Override
  public void afterResponse() {
    if (mcpAttached.compareAndSet(false, true)) {
      mcpReporter.attach(mcpListener);
    }
  }

  @Override
  public Object invoke(RpcParams params) {
    InitializeParams request = params.read(InitializeParams.class);
    String clientVersion = request.protocolVersion();
    if (clientVersion == null || clientVersion.isBlank()) {
      throw new RpcProtocolException(
          RpcProtocol.INVALID_PARAMS, "Не указан protocolVersion", null);
    }
    if (!RpcProtocol.major(clientVersion).equals(RpcProtocol.major(RpcProtocol.VERSION))) {
      throw new RpcProtocolException(RpcProtocol.UNSUPPORTED_VERSION,
          "Версия протокола " + clientVersion + " не поддерживается, harness работает с версией "
              + RpcProtocol.VERSION + ". Обновите приложение",
          null);
    }
    return connection.withState(state -> {
      boolean first = !connection.isInitialized();
      ProviderId active = first ? properties.startProvider() : state.getProvider();
      List<ProviderSummaryResult> providers =
          listProvidersQuery.execute(mapper.toListProvidersCriteria(active));
      if (first) {
        providers.stream()
            .filter(ProviderSummaryResult::active)
            .findFirst()
            .map(mapper::toProviderResult)
            .ifPresent(state::applyProvider);
      }
      connection.markInitialized(clientVersion);
      log.info("RPC client {} initialized with protocol {}", request.client(), clientVersion);
      return mapper.toInitializeResult(
          RpcProtocol.VERSION, HarnessVersion.VALUE, providers, state);
    });
  }
}
