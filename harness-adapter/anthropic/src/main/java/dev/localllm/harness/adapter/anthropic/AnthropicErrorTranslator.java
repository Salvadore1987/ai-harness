package dev.localllm.harness.adapter.anthropic;

import java.net.ConnectException;
import java.net.UnknownHostException;

import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException.Reason;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * Translates failures of the Anthropic SDK into harness exceptions.
 *
 * <p>The SDK raises typed exceptions by status: a rejected key ({@code 401}) makes the provider
 * unavailable, an unknown model ({@code 404}) is a missing model, rate limits ({@code 429}) and
 * server errors ({@code 5xx}, {@code 529 overloaded}) are failed answers, and a network failure
 * means the API cannot be reached. The asynchronous client wraps them, so the cause chain is
 * searched. The messages of SDK exceptions carry the status and the error body of the API, never
 * the API key.
 */
@Component
public class AnthropicErrorTranslator {

  private static final int NOT_FOUND = 404;

  private final String baseUrl;

  /**
   * Creates the translator.
   *
   * @param properties Anthropic settings with the API address
   */
  public AnthropicErrorTranslator(AnthropicProperties properties) {
    this.baseUrl = properties.baseUrl();
  }

  /**
   * Translates a failure of a streaming request that happened before the first chunk.
   *
   * @param error failure raised by the SDK
   * @param model model of the request
   * @return the harness exception to throw
   */
  public HarnessException translateStreamFailure(Throwable error, String model) {
    if (findCause(error, NotFoundException.class) != null) {
      return new ModelNotFoundException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, model);
    }
    return translate(error, "Claude API request for model " + model + " failed");
  }

  /**
   * Translates a failure of a blocking request such as listing models.
   *
   * @param error failure raised by the SDK
   * @return the harness exception to throw
   */
  public HarnessException translateRequestFailure(Throwable error) {
    return translate(error, "Claude API request failed");
  }

  /**
   * Tells whether a request failed because the resource does not exist.
   *
   * @param error failure raised by the SDK
   * @return {@code true} for an HTTP 404 answer
   */
  public boolean isNotFound(Throwable error) {
    AnthropicServiceException response = findCause(error, AnthropicServiceException.class);
    return response != null && response.statusCode() == NOT_FOUND;
  }

  private HarnessException translate(Throwable error, String context) {
    if (findCause(error, UnauthorizedException.class) != null) {
      return new ProviderUnavailableException(
          ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, Reason.CREDENTIALS_REJECTED, error);
    }
    if (isConnectionFailure(error)) {
      return new LlmUnavailableException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, baseUrl,
          error);
    }
    if (findCause(error, RateLimitException.class) != null) {
      return new LlmResponseException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC,
          "Claude API rate limit reached, retry later: " + error.getMessage(), error);
    }
    AnthropicServiceException response = findCause(error, AnthropicServiceException.class);
    if (response != null) {
      return new LlmResponseException(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC,
          "Claude API answered " + response.statusCode() + ": " + response.getMessage(), error);
    }
    return new LlmResponseException(
        ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, context + ": " + error.getMessage(), error);
  }

  private static boolean isConnectionFailure(Throwable error) {
    return findCause(error, AnthropicIoException.class) != null
        || findCause(error, ConnectException.class) != null
        || findCause(error, UnknownHostException.class) != null;
  }

  private static <T extends Throwable> @Nullable T findCause(Throwable error, Class<T> type) {
    Throwable current = error;
    while (current != null) {
      if (type.isInstance(current)) {
        return type.cast(current);
      }
      current = current.getCause();
    }
    return null;
  }
}
