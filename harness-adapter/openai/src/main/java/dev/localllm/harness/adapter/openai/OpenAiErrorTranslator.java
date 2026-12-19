package dev.localllm.harness.adapter.openai;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.Locale;

import com.openai.errors.NotFoundException;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import com.openai.errors.RateLimitException;
import com.openai.errors.UnauthorizedException;
import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.ProviderUnavailableException.Reason;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * Translates failures of the OpenAI SDK into harness exceptions.
 *
 * <p>A rejected key ({@code 401}) makes the provider unavailable. A {@code 404} of a chat request
 * is a missing model only when the API says so, by the error code {@code model_not_found} or by
 * naming the model; otherwise the address of the provider is most likely wrong. Rate limits
 * ({@code 429}) and other error answers are failed answers, and a network failure means the API
 * cannot be reached. The asynchronous client wraps the failures, so the cause chain is searched.
 * The messages of SDK exceptions carry the status and the error body of the API, never the key.
 *
 * <p>Each provider has its own translator, so the errors name the provider and its address.
 */
public class OpenAiErrorTranslator {

  private static final int NOT_FOUND = 404;
  private static final String MODEL_NOT_FOUND = "model_not_found";

  private final ProviderId provider;
  private final String baseUrl;

  /**
   * Creates the translator.
   *
   * @param provider provider whose requests failed
   * @param baseUrl address of its API
   */
  public OpenAiErrorTranslator(ProviderId provider, String baseUrl) {
    this.provider = provider;
    this.baseUrl = baseUrl;
  }

  /**
   * Translates a failure of a streaming request that happened before the first chunk.
   *
   * @param error failure raised by the SDK
   * @param model model of the request
   * @return the harness exception to throw
   */
  public HarnessException translateStreamFailure(Throwable error, String model) {
    NotFoundException notFound = findCause(error, NotFoundException.class);
    if (notFound != null) {
      if (namesMissingModel(notFound, model)) {
        return new ModelNotFoundException(provider, ProviderKind.OPENAI_COMPATIBLE, model);
      }
      return new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
          "provider " + provider + " has no chat completions at " + baseUrl
              + ", check its address: " + notFound.getMessage(), error);
    }
    return translate(error, "request for model " + model + " failed");
  }

  /**
   * Translates a failure of a blocking request such as listing models.
   *
   * @param error failure raised by the SDK
   * @return the harness exception to throw
   */
  public HarnessException translateRequestFailure(Throwable error) {
    return translate(error, "request failed");
  }

  /**
   * Tells whether a failure says something about the provider as a whole, which a fallback such
   * as the configured model list must not hide: a rejected key or an unreachable API.
   *
   * @param error failure raised by the SDK
   * @return {@code true} for a rejected key or a network failure
   */
  public boolean isProviderFailure(Throwable error) {
    return findCause(error, UnauthorizedException.class) != null || isConnectionFailure(error);
  }

  /**
   * Tells whether a request failed because the resource does not exist.
   *
   * @param error failure raised by the SDK
   * @return {@code true} for an HTTP 404 answer
   */
  public boolean isNotFound(Throwable error) {
    OpenAIServiceException response = findCause(error, OpenAIServiceException.class);
    return response != null && response.statusCode() == NOT_FOUND;
  }

  private HarnessException translate(Throwable error, String context) {
    if (findCause(error, UnauthorizedException.class) != null) {
      return new ProviderUnavailableException(
          provider, ProviderKind.OPENAI_COMPATIBLE, Reason.CREDENTIALS_REJECTED, error);
    }
    if (isConnectionFailure(error)) {
      return new LlmUnavailableException(provider, ProviderKind.OPENAI_COMPATIBLE, baseUrl, error);
    }
    if (findCause(error, RateLimitException.class) != null) {
      return new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
          "rate limit of provider " + provider + " reached, retry later: " + error.getMessage(),
          error);
    }
    OpenAIServiceException response = findCause(error, OpenAIServiceException.class);
    if (response != null) {
      return new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
          "provider " + provider + " answered " + response.statusCode() + ": "
              + response.getMessage(), error);
    }
    return new LlmResponseException(provider, ProviderKind.OPENAI_COMPATIBLE,
        context + ": " + error.getMessage(), error);
  }

  private static boolean namesMissingModel(NotFoundException error, String model) {
    if (error.code().filter(MODEL_NOT_FOUND::equals).isPresent()) {
      return true;
    }
    String message = String.valueOf(error.getMessage()).toLowerCase(Locale.ROOT);
    return message.contains(model.toLowerCase(Locale.ROOT)) || message.contains("model");
  }

  private static boolean isConnectionFailure(Throwable error) {
    return findCause(error, OpenAIIoException.class) != null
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
