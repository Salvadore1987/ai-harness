package dev.localllm.harness.infrastructure.in.cli.handlers;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.EmbeddingModelMismatchException;
import dev.localllm.harness.application.exception.EmbeddingModelNotFoundException;
import dev.localllm.harness.application.exception.IndexingInProgressException;
import dev.localllm.harness.application.exception.InvalidCollectionNameException;
import dev.localllm.harness.application.exception.KnowledgeBundleFormatException;
import dev.localllm.harness.application.exception.KnowledgeRequiresProjectException;
import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;

/**
 * Failures of the knowledge base: wrong names and paths, another or missing embedding model, a
 * damaged bundle.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 14)
public class KnowledgeErrorHandler implements CliExceptionHandler {

  @Override
  public boolean supports(Throwable error) {
    return error instanceof CollectionNotFoundException
        || error instanceof InvalidCollectionNameException
        || error instanceof KnowledgeRequiresProjectException
        || error instanceof KnowledgeSourceNotFoundException
        || error instanceof EmbeddingModelNotFoundException
        || error instanceof EmbeddingModelMismatchException
        || error instanceof IndexingInProgressException
        || error instanceof KnowledgeBundleFormatException;
  }

  @Override
  public String describe(Throwable error) {
    return switch (error) {
      case CollectionNotFoundException missing ->
          "Нет коллекции " + missing.getName() + " или она выключена: список — kb list";
      case InvalidCollectionNameException ignored ->
          "Имя коллекции занято или неверно: нужны 1–48 строчных латинских букв, цифр и дефисов";
      case KnowledgeRequiresProjectException ignored ->
          "В чате нет проекта: коллекция проекта доступна только в папке проекта";
      case KnowledgeSourceNotFoundException missing ->
          "Нет папки или файла " + missing.getPath();
      case EmbeddingModelNotFoundException missing -> "Модель эмбеддингов " + missing.getModel()
          + " не установлена. Выполните: ollama pull " + missing.getModel();
      case EmbeddingModelMismatchException mismatch -> "Коллекция " + mismatch.getCollection()
          + " проиндексирована другой моделью эмбеддингов. Выполните: kb index "
          + mismatch.getCollection();
      case IndexingInProgressException ignored ->
          "Коллекция сейчас индексируется: дождитесь конца индексации";
      default -> "Это не архив базы знаний, он повреждён или другой версии ("
          + error.getMessage() + ")";
    };
  }
}
