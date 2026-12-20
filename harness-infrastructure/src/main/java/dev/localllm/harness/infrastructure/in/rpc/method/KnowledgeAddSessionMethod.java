package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.in.AddSessionToKnowledgeUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcKnowledge;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeAddSessionParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcKnowledgeMapper;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code knowledge.addSession}: saves the questions and answers of a session to the collection of
 * conversations and indexes it.
 */
@Component
public class KnowledgeAddSessionMethod implements RpcMethod {

  private final AddSessionToKnowledgeUseCase addSessionToKnowledgeUseCase;
  private final RpcKnowledge knowledge;
  private final RpcConnection connection;
  private final RpcMapper sessionMapper;
  private final RpcKnowledgeMapper mapper;

  /**
   * Creates the method.
   *
   * @param addSessionToKnowledgeUseCase saves and indexes the session
   * @param knowledge directory, jobs and notifications
   * @param connection current session
   * @param sessionMapper reads the session id
   * @param mapper converts params and results
   */
  public KnowledgeAddSessionMethod(AddSessionToKnowledgeUseCase addSessionToKnowledgeUseCase,
      RpcKnowledge knowledge,
      RpcConnection connection,
      RpcMapper sessionMapper,
      RpcKnowledgeMapper mapper) {
    this.addSessionToKnowledgeUseCase = addSessionToKnowledgeUseCase;
    this.knowledge = knowledge;
    this.connection = connection;
    this.sessionMapper = sessionMapper;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "knowledge.addSession";
  }

  @Override
  public Object invoke(RpcParams params) {
    KnowledgeAddSessionParams request = params.read(KnowledgeAddSessionParams.class);
    SessionId sessionId = request.sessionId() == null
        ? connection.withSession(name(), SessionState::getSessionId)
        : sessionMapper.toSessionId(request.sessionId());
    IndexingResult result = knowledge.run(
        () -> addSessionToKnowledgeUseCase.execute(mapper.toAddSessionCommand(sessionId)));
    knowledge.changed(result.collection(), RpcKnowledge.INDEXED);
    return mapper.toIndexResult(result);
  }
}
