package dev.localllm.harness.adapter.openai;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.localllm.harness.adapter.openai.config.OpenAiProperties;
import dev.localllm.harness.adapter.openai.preset.OpenAiPreset;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException.Reason;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiChatAdapterIT {

  @RegisterExtension
  static WireMockExtension api = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final String MODEL = OpenAiTestSupport.MODEL;
  private static final String COMPLETIONS = "/v1/chat/completions";

  private static final ToolSpec READ_FILE = new ToolSpec("read_file", "Reads a file",
      "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"}},"
          + "\"required\":[\"path\"],\"additionalProperties\":false}",
      ToolSource.BUILTIN, null);

  private static final String USAGE = "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\","
      + "\"created\":1,\"model\":\"" + MODEL + "\",\"choices\":[],"
      + "\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":7,\"total_tokens\":19}}\n\n";

  private static final String DONE = "data: [DONE]\n\n";
  private static final OpenAiPreset REPLAYING =
      OpenAiTestSupport.preset(false, true, true, List.of());

  private static final String ANSWER = chunk("{\"role\":\"assistant\",\"content\":\"\"}", null)
      + chunk("{\"reasoning_content\":\"Hmm\"}", null)
      + chunk("{\"content\":\"Hel\"}", null)
      + chunk("{\"content\":\"lo\"}", null)
      + chunk("{}", "stop") + USAGE + DONE;

  @Test
  void stream_WithReasoningAndText_EmitsChunksInOrderAndReportsUsage() {
    // Arrange
    stubCompletions(ANSWER);
    List<ChatChunk> chunks = new ArrayList<>();

    // Act
    ChatCompletion completion = adapter().stream(request(true), chunks::add);

    // Assert
    assertThat(chunks).containsExactly(
        new ChatChunk.Thinking("Hmm"),
        new ChatChunk.Content("Hel"),
        new ChatChunk.Content("lo"));
    assertThat(completion.content()).isEqualTo("Hello");
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.usage()).isEqualTo(new TokenUsage(12, 7));
    assertThat(completion.toolCalls()).isEmpty();
    assertThat(completion.providerState()).isNull();
  }

  @Test
  void stream_WithReasoningFieldOfOpenRouter_ShowsItAsThinking() {
    // Arrange
    stubCompletions(chunk("{\"reasoning\":\"Let me see\"}", null)
        + chunk("{\"content\":\"42\"}", "stop") + DONE);
    List<ChatChunk> chunks = new ArrayList<>();

    // Act
    adapter().stream(request(true), chunks::add);

    // Assert
    assertThat(chunks).containsExactly(
        new ChatChunk.Thinking("Let me see"), new ChatChunk.Content("42"));
  }

  @Test
  void stream_WithThinkingDisabled_HidesTheReasoning() {
    // Arrange
    stubCompletions(ANSWER);
    List<ChatChunk> chunks = new ArrayList<>();

    // Act
    ChatCompletion completion = adapter().stream(request(false), chunks::add);

    // Assert
    assertThat(chunks).containsExactly(new ChatChunk.Content("Hel"), new ChatChunk.Content("lo"));
    assertThat(completion.content()).isEqualTo("Hello");
  }

  @Test
  void stream_ByDefault_SendsModelHistoryAndUsageOptionWithoutLimitOrEffort() {
    // Arrange
    stubCompletions(ANSWER);

    // Act
    adapter().stream(request(true), chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withHeader("Authorization", equalTo("Bearer " + OpenAiTestSupport.API_KEY))
        .withRequestBody(matchingJsonPath("$.model", equalTo(MODEL)))
        .withRequestBody(matchingJsonPath("$.stream", equalTo("true")))
        .withRequestBody(matchingJsonPath("$.stream_options.include_usage", equalTo("true")))
        .withRequestBody(matchingJsonPath("$.messages[0].role", equalTo("system")))
        .withRequestBody(matchingJsonPath("$.messages[0].content", equalTo("Be brief")))
        .withRequestBody(matchingJsonPath("$.messages[1].role", equalTo("user")))
        .withRequestBody(matchingJsonPath("$.messages[1].content", equalTo("hi")))
        .withRequestBody(matchingJsonPath("$.max_tokens", absent()))
        .withRequestBody(matchingJsonPath("$.max_completion_tokens", absent()))
        .withRequestBody(matchingJsonPath("$.reasoning_effort", absent()))
        .withRequestBody(matchingJsonPath("$.tools", absent())));
  }

  @ParameterizedTest
  @CsvSource({
      "false, max_tokens, max_completion_tokens",
      "true, max_completion_tokens, max_tokens"})
  void stream_WithOutputLimit_NamesItAsThePresetSays(
      boolean maxCompletionTokens, String sent, String notSent) {
    // Arrange
    stubCompletions(ANSWER);
    OpenAiChatAdapter adapter = adapter(OpenAiTestSupport.properties(4096), maxCompletionTokens,
        List.of());

    // Act
    adapter.stream(request(true), chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$." + sent, equalTo("4096")))
        .withRequestBody(matchingJsonPath("$." + notSent, absent())));
  }

  @Test
  void stream_ForModelMarkedAsReasoning_SendsTheReasoningEffort() {
    // Arrange
    stubCompletions(ANSWER);
    OpenAiChatAdapter adapter = adapter(OpenAiTestSupport.properties(), false,
        List.of(new ProviderModel(MODEL, 256_000, true)));

    // Act
    adapter.stream(request(true), chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.reasoning_effort", equalTo("medium"))));
  }

  @Test
  void stream_WithToolCallsInterleavedByIndex_ReturnsThemInOrderAndOffersTheTools() {
    // Arrange
    stubCompletions(
        chunk(toolCall(0, "call_1", "read_file", "{\\\"pa"), null)
            + chunk(toolCall(1, "call_2", "read_file", ""), null)
            + chunk(toolCall(1, null, null, "{\\\"path\\\":\\\"B.java\\\"}"), null)
            + chunk(toolCall(0, null, null, "th\\\":\\\"A.java\\\"}"), null)
            + chunk("{}", "tool_calls") + USAGE + DONE);

    // Act
    ChatCompletion completion = adapter().stream(toolRequest(), chunk -> { });

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.toolCallError()).isNull();
    assertThat(completion.toolCalls()).containsExactly(
        new ToolCall("call_1", "read_file", "{\"path\":\"A.java\"}"),
        new ToolCall("call_2", "read_file", "{\"path\":\"B.java\"}"));
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.tools[0].type", equalTo("function")))
        .withRequestBody(matchingJsonPath("$.tools[0].function.name", equalTo("read_file")))
        .withRequestBody(matchingJsonPath(
            "$.tools[0].function.parameters.required[0]", equalTo("path")))
        .withRequestBody(matchingJsonPath(
            "$.tools[0].function.parameters.additionalProperties", equalTo("false"))));
  }

  @Test
  void stream_WithArgumentsMissingRequiredProperty_ReturnsErrorInsteadOfCall() {
    // Arrange
    stubCompletions(chunk(toolCall(0, "call_1", "read_file", "{}"), null)
        + chunk("{}", "tool_calls") + DONE);

    // Act
    ChatCompletion completion = adapter().stream(toolRequest(), chunk -> { });

    // Assert
    assertThat(completion.toolCalls()).isEmpty();
    assertThat(completion.toolCallError())
        .contains("read_file", "required property \"path\" is missing");
  }

  @Test
  void stream_WithArgumentsThatAreNotJson_ReturnsErrorInsteadOfCall() {
    // Arrange
    stubCompletions(chunk(toolCall(0, "call_1", "read_file", "{\\\"path\\\":"), null)
        + chunk("{}", "tool_calls") + DONE);

    // Act
    ChatCompletion completion = adapter().stream(toolRequest(), chunk -> { });

    // Assert
    assertThat(completion.toolCalls()).isEmpty();
    assertThat(completion.toolCallError()).contains("read_file", "not valid JSON");
  }

  @Test
  void stream_WhenOutputLimitCutsToolCall_EndsInterruptedWithoutCalls() {
    // Arrange
    stubCompletions(chunk("{\"content\":\"Reading\"}", null)
        + chunk(toolCall(0, "call_1", "read_file", "{\\\"pa"), "length") + DONE);

    // Act
    ChatCompletion completion = adapter().stream(toolRequest(), chunk -> { });

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.INTERRUPTED);
    assertThat(completion.content()).isEqualTo("Reading");
    assertThat(completion.toolCalls()).isEmpty();
  }

  @Test
  void stream_WhenContentFilterStopsTheAnswer_ThrowsLlmResponseException() {
    // Arrange
    stubCompletions(chunk("{\"content\":\"\"}", "content_filter") + DONE);

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOfSatisfying(LlmResponseException.class,
            error -> assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER))
        .hasMessageContaining("declined the request (content filter)");
  }

  @Test
  void stream_WithRefusal_ThrowsWithTheRefusalText() {
    // Arrange
    stubCompletions(chunk("{\"refusal\":\"I can't help with that.\"}", null)
        + chunk("{}", "stop") + DONE);

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOf(LlmResponseException.class)
        .hasMessageContaining("declined the request: I can't help with that.");
  }

  @Test
  void stream_WhenStreamEndsWithoutFinishReason_EndsInterrupted() {
    // Arrange
    stubCompletions(chunk("{\"content\":\"Hel\"}", null) + DONE);

    // Act
    ChatCompletion completion = adapter().stream(request(true), chunk -> { });

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.INTERRUPTED);
    assertThat(completion.content()).isEqualTo("Hel");
  }

  @Test
  void stream_WhenStreamIsEmpty_ThrowsLlmResponseException() {
    // Arrange
    stubCompletions(DONE);

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOf(LlmResponseException.class)
        .hasMessageContaining("ended without an answer");
  }

  @Test
  void stream_WhenConnectionBreaksAfterFirstChunk_EndsInterruptedWithThePartialAnswer()
      throws Exception {
    // Arrange
    List<ChatChunk> chunks = new ArrayList<>();
    try (ServerSocket server = new ServerSocket(0)) {
      CompletableFuture<Void> serving = CompletableFuture.runAsync(() -> answerThenDrop(server,
          chunk("{\"reasoning_content\":\"Hmm\"}", null) + chunk("{\"content\":\"Hel\"}", null)));
      String baseUrl = "http://localhost:" + server.getLocalPort() + "/v1";
      OpenAiChatAdapter adapter = OpenAiTestSupport.chatAdapter(
          OpenAiTestSupport.client(baseUrl), baseUrl, OpenAiTestSupport.properties(), false,
          List.of());

      // Act
      ChatCompletion completion = adapter.stream(request(true), chunks::add);

      // Assert
      serving.get(2, TimeUnit.SECONDS);
      assertThat(completion.status()).isEqualTo(TurnStatus.INTERRUPTED);
      assertThat(completion.content()).isEqualTo("Hel");
      assertThat(chunks).containsExactly(
          new ChatChunk.Thinking("Hmm"), new ChatChunk.Content("Hel"));
    }
  }

  @Test
  void stream_WithToolLoopHistory_SendsCallsAndResultsBackWithoutReasoning() {
    // Arrange
    stubCompletions(ANSWER);
    ToolCall call = new ToolCall("call_1", "read_file", "{\"path\":\"A.java\"}");
    ToolCall unreadable = ToolCall.parseError();
    ChatRequest request = new ChatRequest(OpenAiTestSupport.PROVIDER, MODEL, List.of(
        new ChatMessage(Role.USER, "what does A do?"),
        ChatMessage.assistant("", List.of(call, unreadable)),
        ChatMessage.toolResult(new ToolResult("call_1", "read_file", "class A {}", false, false,
            Duration.ZERO)),
        ChatMessage.toolResult(new ToolResult(unreadable.id(), ToolCall.PARSE_ERROR,
            "the tool call could not be read", true, false, Duration.ZERO))),
        true, List.of(READ_FILE));

    // Act
    adapter().stream(request, chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.messages[1].role", equalTo("assistant")))
        .withRequestBody(matchingJsonPath("$.messages[1].content", absent()))
        .withRequestBody(matchingJsonPath("$.messages[1].tool_calls.length()", equalTo("1")))
        .withRequestBody(matchingJsonPath("$.messages[1].tool_calls[0].id", equalTo("call_1")))
        .withRequestBody(
            matchingJsonPath("$.messages[1].tool_calls[0].type", equalTo("function")))
        .withRequestBody(matchingJsonPath("$.messages[1].tool_calls[0].function.arguments",
            equalTo("{\"path\":\"A.java\"}")))
        .withRequestBody(matchingJsonPath("$.messages[2].role", equalTo("tool")))
        .withRequestBody(matchingJsonPath("$.messages[2].tool_call_id", equalTo("call_1")))
        .withRequestBody(matchingJsonPath("$.messages[2].content", equalTo("class A {}")))
        .withRequestBody(matchingJsonPath("$.messages[3].role", equalTo("user")))
        .withRequestBody(matchingJsonPath("$.messages[3].content",
            equalTo("the tool call could not be read"))));
  }

  @Test
  void stream_ForApiThatNeedsReasoningBack_KeepsItInTheProviderState() {
    // Arrange
    stubCompletions(ANSWER);
    OpenAiChatAdapter adapter = adapter(REPLAYING, List.of());

    // Act
    ChatCompletion completion = adapter.stream(request(false), chunk -> { });

    // Assert
    assertThat(completion.providerState())
        .isEqualTo(new ProviderState(OpenAiTestSupport.PROVIDER, "Hmm"));
  }

  @Test
  void stream_ForApiThatDoesNotNeedReasoningBack_KeepsNoProviderState() {
    // Arrange
    stubCompletions(ANSWER);

    // Act
    ChatCompletion completion = adapter().stream(request(true), chunk -> { });

    // Assert
    assertThat(completion.providerState()).isNull();
  }

  @Test
  void stream_ForApiThatNeedsReasoningBack_SendsItWithEveryAssistantMessage() {
    // Arrange
    stubCompletions(ANSWER);
    ToolCall call = new ToolCall("call_1", "read_file", "{\"path\":\"A.java\"}");
    ChatRequest request = new ChatRequest(OpenAiTestSupport.PROVIDER, MODEL, List.of(
        new ChatMessage(Role.USER, "hi"),
        ChatMessage.assistant("Hello", List.of(),
            new ProviderState(ProviderId.of("other"), "signed")),
        new ChatMessage(Role.USER, "what does A do?"),
        ChatMessage.assistant("", List.of(call),
            new ProviderState(OpenAiTestSupport.PROVIDER, "I should read A")),
        ChatMessage.toolResult(new ToolResult("call_1", "read_file", "class A {}", false, false,
            Duration.ZERO))),
        true, List.of(READ_FILE));

    // Act
    adapter(REPLAYING, List.of()).stream(request, chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.messages[1].reasoning_content", equalTo("")))
        .withRequestBody(matchingJsonPath("$.messages[3].reasoning_content",
            equalTo("I should read A")))
        .withRequestBody(matchingJsonPath("$.messages[3].tool_calls[0].id", equalTo("call_1"))));
  }

  @Test
  void stream_ForApiWithoutUsageOption_SendsNoStreamOptions() {
    // Arrange
    stubCompletions(ANSWER);

    // Act
    adapter(OpenAiTestSupport.preset(false, false, false, List.of()), List.of())
        .stream(request(true), chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.stream_options", absent())));
  }

  @Test
  void stream_WhenApiDoesNotAcceptTheConfiguredEffort_SendsTheNearestHigherOne() {
    // Arrange
    stubCompletions(ANSWER);
    OpenAiPreset preset = OpenAiTestSupport.preset(false, false, true,
        List.of("low", "high", "max"));

    // Act
    adapter(preset, List.of(new ProviderModel(MODEL, null, true)))
        .stream(request(true), chunk -> { });

    // Assert
    api.verify(postRequestedFor(urlEqualTo(COMPLETIONS))
        .withRequestBody(matchingJsonPath("$.reasoning_effort", equalTo("high"))));
  }

  @Test
  void stream_WithContentAsListOfParts_ShowsThinkingPartsAsThinkingAndTextAsAnswer() {
    // Arrange
    stubCompletions(chunk("{\"role\":\"assistant\",\"content\":[{\"type\":\"thinking\","
            + "\"thinking\":[{\"type\":\"text\",\"text\":\"Hmm\"}]}]}", null)
        + chunk("{\"content\":[{\"type\":\"text\",\"text\":\"Hel\"}]}", null)
        + chunk("{\"content\":\"lo\"}", null)
        + chunk("{}", "stop") + USAGE + DONE);
    List<ChatChunk> chunks = new ArrayList<>();

    // Act
    ChatCompletion completion = adapter().stream(request(true), chunks::add);

    // Assert
    assertThat(chunks).containsExactly(new ChatChunk.Thinking("Hmm"),
        new ChatChunk.Content("Hel"), new ChatChunk.Content("lo"));
    assertThat(completion.content()).isEqualTo("Hello");
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
  }

  @Test
  void stream_WhenKeyIsRejected_ThrowsProviderUnavailableWithoutTheKey() {
    // Arrange
    stubError(401, "invalid_api_key", "Incorrect API key provided");

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOfSatisfying(ProviderUnavailableException.class, error -> {
          assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER);
          assertThat(error.getReason()).isEqualTo(Reason.CREDENTIALS_REJECTED);
        })
        .hasMessageNotContaining(OpenAiTestSupport.API_KEY);
  }

  @Test
  void stream_WhenModelIsUnknown_ThrowsModelNotFound() {
    // Arrange
    stubError(404, "model_not_found", "The model `grok-5` does not exist");

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOfSatisfying(ModelNotFoundException.class, error -> {
          assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER);
          assertThat(error.getModel()).isEqualTo(MODEL);
        });
  }

  @Test
  void stream_WhenAddressHasNoChatCompletions_ThrowsWithAHintAboutTheAddress() {
    // Arrange
    api.stubFor(post(COMPLETIONS).willReturn(aResponse().withStatus(404)
        .withHeader("Content-Type", "text/plain").withBody("404 page not found")));

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOf(LlmResponseException.class)
        .hasMessageContaining("check its address");
  }

  @ParameterizedTest
  @CsvSource({
      "429, rate_limit_exceeded, retry later",
      "500, server_error, answered 500",
      "503, overloaded, answered 503"})
  void stream_WhenApiFails_ThrowsLlmResponseExceptionWithoutTheKey(
      int status, String code, String expected) {
    // Arrange
    stubError(status, code, "boom");

    // Act & Assert
    assertThatThrownBy(() -> adapter().stream(request(true), chunk -> { }))
        .isInstanceOfSatisfying(LlmResponseException.class,
            error -> assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER))
        .hasMessageContaining(expected)
        .hasMessageNotContaining(OpenAiTestSupport.API_KEY);
  }

  @Test
  void stream_WhenApiIsUnreachable_ThrowsLlmUnavailable() {
    // Arrange
    String baseUrl = "http://localhost:1/v1";
    OpenAiChatAdapter adapter = OpenAiTestSupport.chatAdapter(OpenAiTestSupport.client(baseUrl),
        baseUrl, OpenAiTestSupport.properties(), false, List.of());

    // Act & Assert
    assertThatThrownBy(() -> adapter.stream(request(true), chunk -> { }))
        .isInstanceOfSatisfying(LlmUnavailableException.class, error -> {
          assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER);
          assertThat(error.getBaseUrl()).isEqualTo(baseUrl);
        });
  }

  @Test
  void cancelActive_WhileWaitingForTheResponse_EndsTurnAsCancelledQuickly() throws Exception {
    // Arrange
    api.stubFor(post(COMPLETIONS).willReturn(aResponse()
        .withHeader("Content-Type", "text/event-stream")
        .withBody(ANSWER)
        .withFixedDelay(5_000)));
    OpenAiChatAdapter adapter = adapter();
    CompletableFuture<ChatCompletion> turn =
        CompletableFuture.supplyAsync(() -> adapter.stream(request(true), chunk -> { }));
    TimeUnit.MILLISECONDS.sleep(300);

    // Act
    adapter.cancelActive();

    // Assert
    ChatCompletion completion = turn.get(2, TimeUnit.SECONDS);
    assertThat(completion.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(completion.elapsed()).isLessThan(Duration.ofSeconds(2));
  }

  @Test
  void cancelActive_TwoStreams_EndsBothAsCancelledQuickly() throws Exception {
    // Arrange
    api.stubFor(post(COMPLETIONS).willReturn(aResponse()
        .withHeader("Content-Type", "text/event-stream")
        .withBody(ANSWER)
        .withFixedDelay(5_000)));
    OpenAiChatAdapter adapter = adapter();
    CompletableFuture<ChatCompletion> first =
        CompletableFuture.supplyAsync(() -> adapter.stream(request(true), chunk -> { }));
    CompletableFuture<ChatCompletion> second =
        CompletableFuture.supplyAsync(() -> adapter.stream(request(true), chunk -> { }));
    TimeUnit.MILLISECONDS.sleep(300);

    // Act
    adapter.cancelActive();

    // Assert
    assertThat(first.get(2, TimeUnit.SECONDS).status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(second.get(2, TimeUnit.SECONDS).status()).isEqualTo(TurnStatus.CANCELLED);
  }

  private static OpenAiChatAdapter adapter(OpenAiPreset preset, List<ProviderModel> models) {
    String baseUrl = api.baseUrl() + "/v1";
    return OpenAiTestSupport.chatAdapter(OpenAiTestSupport.client(baseUrl), baseUrl,
        OpenAiTestSupport.properties(), preset, models);
  }

  private static OpenAiChatAdapter adapter() {
    return adapter(OpenAiTestSupport.properties(), false, List.of());
  }

  private static OpenAiChatAdapter adapter(OpenAiProperties properties,
      boolean maxCompletionTokens, List<ProviderModel> models) {
    String baseUrl = api.baseUrl() + "/v1";
    return OpenAiTestSupport.chatAdapter(OpenAiTestSupport.client(baseUrl), baseUrl, properties,
        maxCompletionTokens, models);
  }

  private static ChatRequest request(boolean thinking) {
    return new ChatRequest(OpenAiTestSupport.PROVIDER, MODEL,
        List.of(new ChatMessage(Role.SYSTEM, "Be brief"), new ChatMessage(Role.USER, "hi")),
        thinking);
  }

  private static ChatRequest toolRequest() {
    return new ChatRequest(OpenAiTestSupport.PROVIDER, MODEL,
        List.of(new ChatMessage(Role.USER, "what does Calc do?")), true, List.of(READ_FILE));
  }

  /**
   * Answers one request with the start of an event stream that promises more bytes than it
   * sends, then closes the connection.
   */
  private static void answerThenDrop(ServerSocket server, String partialSse) {
    try (Socket socket = server.accept()) {
      readRequest(socket.getInputStream());
      byte[] body = partialSse.getBytes(StandardCharsets.UTF_8);
      OutputStream out = socket.getOutputStream();
      out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n"
          + "Content-Length: " + (body.length + 10_000) + "\r\n\r\n")
          .getBytes(StandardCharsets.US_ASCII));
      out.write(body);
      out.flush();
      TimeUnit.MILLISECONDS.sleep(200);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Reads the request, so that closing the socket does not reset the connection early. */
  private static void readRequest(InputStream in) throws IOException {
    StringBuilder headers = new StringBuilder();
    while (!headers.toString().endsWith("\r\n\r\n")) {
      int next = in.read();
      if (next < 0) {
        return;
      }
      headers.append((char) next);
    }
    Matcher length = Pattern.compile("(?i)content-length: *(\\d+)").matcher(headers);
    if (length.find()) {
      in.readNBytes(Integer.parseInt(length.group(1)));
    }
  }

  private static void stubError(int status, String code, String message) {
    api.stubFor(post(COMPLETIONS).willReturn(aResponse()
        .withStatus(status)
        .withHeader("Content-Type", "application/json")
        .withBody("{\"error\":{\"message\":\"" + message + "\",\"type\":\"invalid_request_error\","
            + "\"param\":null,\"code\":\"" + code + "\"}}")));
  }

  private static void stubCompletions(String sse) {
    api.stubFor(post(COMPLETIONS).willReturn(aResponse()
        .withHeader("Content-Type", "text/event-stream")
        .withBody(sse)));
  }

  private static String chunk(String delta, String finishReason) {
    return "data: {\"id\":\"c1\",\"object\":\"chat.completion.chunk\",\"created\":1,"
        + "\"model\":\"" + MODEL + "\",\"choices\":[{\"index\":0,\"delta\":" + delta
        + ",\"finish_reason\":" + (finishReason == null ? "null" : "\"" + finishReason + "\"")
        + "}]}\n\n";
  }

  private static String toolCall(int index, String id, String name, String arguments) {
    StringBuilder function = new StringBuilder("{");
    if (name != null) {
      function.append("\"name\":\"").append(name).append("\",");
    }
    function.append("\"arguments\":\"").append(arguments).append("\"}");
    return "{\"tool_calls\":[{\"index\":" + index
        + (id == null ? "" : ",\"id\":\"" + id + "\",\"type\":\"function\"")
        + ",\"function\":" + function + "}]}";
  }
}
