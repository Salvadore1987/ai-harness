package dev.localllm.harness.infrastructure.out.provider;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ProviderConnectionException;
import dev.localllm.harness.application.exception.ProviderConnectionException.Reason;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.fixture.FakeLlmProviderFactory;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.ProviderTestOutcome;
import dev.localllm.harness.application.model.Secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FactoryProviderConnectionAdapterTest {

  private static final ProviderId CLAUDE_WORK = new ProviderId("claude-work");
  private static final String WORK_KEY = "sk-ant-work-1234wxyz";
  private static final ProviderDefinition DEFINITION = new ProviderDefinition(CLAUDE_WORK,
      "Claude at work", ProviderKind.ANTHROPIC, "anthropic",
      URI.create("https://api.anthropic.com"), "claude-opus-5-5", List.of(), Map.of(), null,
      Map.of(), ProviderSource.STORED, null);

  private final FakeLlmProviderFactory factory = new FakeLlmProviderFactory(ProviderKind.ANTHROPIC);
  private final FactoryProviderConnectionAdapter adapter =
      new FactoryProviderConnectionAdapter(new LlmProviderFactories(List.of(factory)));

  @Test
  void test_ReachableProvider_ListsModelsAsksTheDefaultModelAndClosesTheProvider() {
    // Arrange
    factory.scripting(provider -> {
      provider.chatModel().respondWith(new ChatChunk.Content(" OK\n"));
      return provider;
    });

    // Act
    ProviderTestOutcome outcome = adapter.test(DEFINITION, Secret.of(WORK_KEY));

    // Assert
    assertThat(outcome).isEqualTo(new ProviderTestOutcome(List.of("claude-opus-5-5"), "OK"));
    assertThat(factory.created()).singleElement().satisfies(created -> {
      assertThat(created.apiKey()).isEqualTo(WORK_KEY);
      assertThat(created.adapters().closeCount()).isEqualTo(1);
      assertThat(created.adapters().chatModel().requests()).singleElement()
          .satisfies(request -> {
            assertThat(request.model()).isEqualTo("claude-opus-5-5");
            assertThat(request.thinkingEnabled()).isFalse();
            assertThat(request.tools()).isEmpty();
            assertThat(request.messages()).extracting(ChatMessage::content)
                .containsExactly(FactoryProviderConnectionAdapter.PROMPT);
          });
    });
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("failures")
  void test_FailingProvider_ExplainsWhyAndClosesTheProvider(
      String name, RuntimeException failure, Reason reason) {
    // Arrange
    factory.scripting(provider -> provider.failListingWith(failure));

    // Act & Assert
    assertThatThrownBy(() -> adapter.test(DEFINITION, null))
        .isInstanceOfSatisfying(ProviderConnectionException.class, error -> {
          assertThat(error.getProvider()).isEqualTo(CLAUDE_WORK);
          assertThat(error.getReason()).isEqualTo(reason);
        });
    assertThat(factory.created()).singleElement()
        .satisfies(created -> assertThat(created.adapters().closeCount()).isEqualTo(1));
  }

  @Test
  void test_KindWithoutModule_Fails() {
    // Arrange
    FactoryProviderConnectionAdapter withoutClaude = new FactoryProviderConnectionAdapter(
        new LlmProviderFactories(List.of(new FakeLlmProviderFactory(ProviderKind.OLLAMA))));

    // Act & Assert
    assertThatThrownBy(() -> withoutClaude.test(DEFINITION, null))
        .isInstanceOfSatisfying(ProviderConnectionException.class,
            error -> assertThat(error.getReason()).isEqualTo(Reason.FAILED));
  }

  static Stream<Arguments> failures() {
    return Stream.of(
        Arguments.of("unreachable", new LlmUnavailableException(CLAUDE_WORK,
            ProviderKind.ANTHROPIC, "https://api.anthropic.com", new RuntimeException("down")),
            Reason.UNREACHABLE),
        Arguments.of("key rejected", new ProviderUnavailableException(CLAUDE_WORK,
            ProviderKind.ANTHROPIC, ProviderUnavailableException.Reason.CREDENTIALS_REJECTED,
            null), Reason.CREDENTIALS_REJECTED),
        Arguments.of("no model", new ModelNotFoundException(CLAUDE_WORK, ProviderKind.ANTHROPIC,
            "claude-opus-5-5"), Reason.MODEL_NOT_FOUND),
        Arguments.of("error answer", new LlmResponseException(CLAUDE_WORK,
            ProviderKind.ANTHROPIC, "Claude API answered 500"), Reason.FAILED),
        Arguments.of("engine not started", new AgentEngineUnavailableException(CLAUDE_WORK,
            ProviderKind.CLAUDE_CODE, "claude is not found", null), Reason.FAILED),
        Arguments.of("trial turn failed", new AgentEngineFailedException(CLAUDE_WORK,
            ProviderKind.CLAUDE_CODE, "error_during_execution", null), Reason.FAILED));
  }
}
