package dev.localllm.harness.infrastructure.in.rpc.method;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListSkillsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillsListParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code skills.list}: the skills a directory sees, for the command palette and the {@code /}
 * completion; without {@code cwd} the global skills only.
 */
@Component
public class SkillsListMethod implements RpcMethod {

  private final ListSkillsQuery listSkillsQuery;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listSkillsQuery lists the skills
   * @param mapper converts params and results
   */
  public SkillsListMethod(ListSkillsQuery listSkillsQuery, RpcMapper mapper) {
    this.listSkillsQuery = listSkillsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "skills.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    SkillsListParams request = params.read(SkillsListParams.class);
    Path cwd = request.cwd() == null ? null : RpcParams.directory(request.cwd());
    return mapper.toSkillsListResult(
        listSkillsQuery.execute(mapper.toListSkillsCriteria(cwd)));
  }
}
