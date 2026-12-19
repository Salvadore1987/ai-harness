package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.TestProviderUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderTestParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcProviderMapper;

/**
 * {@code provider.test}: tries a configuration before or after it is saved: lists its models and
 * asks the default model for a short answer.
 */
@Component
public class ProviderTestMethod implements RpcMethod {

  private final TestProviderUseCase testProviderUseCase;
  private final RpcProviderMapper mapper;

  /**
   * Creates the method.
   *
   * @param testProviderUseCase tries the configuration
   * @param mapper converts params and results
   */
  public ProviderTestMethod(TestProviderUseCase testProviderUseCase, RpcProviderMapper mapper) {
    this.testProviderUseCase = testProviderUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.test";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderTestParams request = params.read(ProviderTestParams.class);
    return mapper.toTestResultDto(testProviderUseCase.execute(
        mapper.toTestCommand(RpcParams.required(request.draft(), "draft"))));
  }
}
