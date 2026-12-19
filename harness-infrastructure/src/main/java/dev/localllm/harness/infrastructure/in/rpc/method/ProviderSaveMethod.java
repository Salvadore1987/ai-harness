package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.port.in.SaveProviderUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcNotifier;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcProviderMapper;

/**
 * {@code provider.save}: adds a provider or changes a stored one, then sends
 * {@code provider.changed}. The only method that takes an API key.
 */
@Component
public class ProviderSaveMethod implements RpcMethod {

  private final SaveProviderUseCase saveProviderUseCase;
  private final RpcNotifier notifier;
  private final RpcProviderMapper mapper;

  /**
   * Creates the method.
   *
   * @param saveProviderUseCase stores the configuration and the key
   * @param notifier announces the change
   * @param mapper converts params and results
   */
  public ProviderSaveMethod(SaveProviderUseCase saveProviderUseCase, RpcNotifier notifier,
      RpcProviderMapper mapper) {
    this.saveProviderUseCase = saveProviderUseCase;
    this.notifier = notifier;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.save";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderSaveParams request = params.read(ProviderSaveParams.class);
    ProviderDefinitionResult saved = saveProviderUseCase.execute(mapper.toSaveCommand(
        request.mode(), RpcParams.required(request.draft(), "draft")));
    notifier.notify("provider.changed",
        mapper.toChangedParams(saved.provider(), RpcProviderMapper.SAVED));
    return mapper.toDefinitionDto(saved);
  }
}
