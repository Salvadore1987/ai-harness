package dev.localllm.harness.infrastructure.config;

import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import dev.localllm.harness.infrastructure.in.rpc.dto.AgentAutostartDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDeletedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDocParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentImportPreviewParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentImportPreviewResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentParallelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentProblemDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentProblemsResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSavedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentTakenDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentValidateParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AnswerSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRequestedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRespondParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ApprovalRespondResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.CompactionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ContextUsageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.EngineUsageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.HistoryMessageDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.InitializeParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.InitializeResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeAddSessionParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCollectionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeCreateParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeHitDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeImportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeImportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeIndexResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeListParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeProgressParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSearchParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSearchResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeSourceDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeToggleDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.KnowledgeUpdateParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.LogParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.McpStatusParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryAddParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryEntryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryListParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryToggleDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.MemoryUpdateParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModeSetParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelListParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelStopParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelSwitchParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.PrefixParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProjectInitResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDefinitionListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDraftDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderKindParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOptionChoiceDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOptionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderOverridesDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderPresetDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderPresetListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSwitchParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderTestParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderTestResultDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.PurgeResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcError;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcErrorData;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcFailure;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcNotification;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcRequest;
import dev.localllm.harness.infrastructure.in.rpc.dto.RpcSuccess;
import dev.localllm.harness.infrastructure.in.rpc.dto.RunningModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.RunningModelListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SavedAnswerDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionAgentHistoryParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDeleteResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionExportParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionExportResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionHistoryParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionHistoryResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionModeChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionResumeParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStartParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionStateDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ShutdownResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillsListParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SkillsListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.StoppedModelDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ThinkingResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ThinkingToggleParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolCallDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.ToolSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnAgentWaitingParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCancelParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnCompleteParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnErrorParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnSendParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnSendResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnTextParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolCallParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.TurnToolResultParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDefinitionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDeletedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeFailureDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowNodeStateDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowPositionDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowProblemDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowProblemsResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunCancelResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunChangedParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunDecideParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunEventParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunGetResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunIdResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunListResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunResumeParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunStartParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunStartResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowRunSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSavedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowSummaryDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowToolResultDto;
import dev.localllm.harness.infrastructure.in.rpc.dto.WorkflowValidateParams;
import dev.localllm.harness.infrastructure.out.agents.dto.NewAgentArguments;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlChunkLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlFileLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleManifest;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeManifest;
import dev.localllm.harness.infrastructure.out.mcp.dto.McpServersFile;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlLine;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlMemoryLine;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlProviderState;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlToolCall;
import dev.localllm.harness.infrastructure.out.provider.dto.ProvidersFile;
import dev.localllm.harness.infrastructure.out.provider.dto.StoredProvider;
import dev.localllm.harness.infrastructure.out.provider.dto.StoredProviderModel;
import dev.localllm.harness.infrastructure.out.secret.dto.VaultEntry;
import dev.localllm.harness.infrastructure.out.secret.dto.VaultFile;
import dev.localllm.harness.infrastructure.out.tools.AgentTools;
import dev.localllm.harness.infrastructure.out.tools.AnswerTools;
import dev.localllm.harness.infrastructure.out.tools.ChatTools;
import dev.localllm.harness.infrastructure.out.tools.FileTools;
import dev.localllm.harness.infrastructure.out.tools.HttpTools;
import dev.localllm.harness.infrastructure.out.tools.KnowledgeTools;
import dev.localllm.harness.infrastructure.out.tools.MemoryTools;
import dev.localllm.harness.infrastructure.out.tools.PlainTextResultConverter;
import dev.localllm.harness.infrastructure.out.tools.PlanTools;
import dev.localllm.harness.infrastructure.out.tools.ShellTools;
import dev.localllm.harness.infrastructure.out.tools.SkillTools;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFile;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFileNode;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowFilePosition;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunEventLine;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFile;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFileAgent;
import dev.localllm.harness.infrastructure.out.workflow.dto.WorkflowRunFileNode;

/**
 * Reflection that Spring AOT does not register on its own, needed by the native image.
 */
@Configuration(proxyBeanMethods = false)
@ImportRuntimeHints(NativeHintsConfig.Hints.class)
public class NativeHintsConfig {

  /**
   * Registers the hints.
   */
  static class Hints implements RuntimeHintsRegistrar {

    /** Hibernate Validator reads the components of the nested settings records. */
    private static final Class<?>[] VALIDATED_PROPERTIES = {
        HarnessProperties.class,
        HarnessProperties.Thinking.class,
        HarnessProperties.Context.class,
        HarnessProperties.Agent.class,
        HarnessProperties.Tools.class,
        HarnessProperties.Mcp.class,
        HarnessProperties.Instructions.class, HarnessProperties.Memory.class,
        HarnessProperties.Knowledge.class,
        HarnessProperties.Skills.class,
        HarnessProperties.Secrets.class,
    };

    /** Spring AI calls the {@code @Tool} methods and creates their result converter. */
    private static final Class<?>[] TOOLS = {
        FileTools.class, ShellTools.class, HttpTools.class, AnswerTools.class,
        MemoryTools.class, SkillTools.class, KnowledgeTools.class, ChatTools.class,
        PlanTools.class, AgentTools.class, PlainTextResultConverter.class,
    };

    /** Read and written by Jackson. */
    private static final Class<?>[] JSON_TYPES = {
        JsonlLine.class, JsonlToolCall.class, JsonlProviderState.class, McpServersFile.class,
        KnowledgeBundleManifest.class, KnowledgeBundleLine.class,
        KnowledgeManifest.class, JsonlChunkLine.class, JsonlFileLine.class,
        JsonlMemoryLine.class, ProvidersFile.class, StoredProvider.class,
        StoredProviderModel.class, VaultFile.class, VaultEntry.class,
        KnowledgeSourceDto.class, KnowledgeCollectionDto.class, KnowledgeListParams.class,
        KnowledgeListResult.class, KnowledgeCreateParams.class, KnowledgeUpdateParams.class,
        KnowledgeReferenceParams.class, KnowledgeIndexResult.class, KnowledgeCancelResult.class,
        KnowledgeSearchParams.class, KnowledgeHitDto.class, KnowledgeSearchResult.class,
        KnowledgeExportParams.class, KnowledgeExportResult.class, KnowledgeImportParams.class,
        KnowledgeImportResult.class, KnowledgeToggleParams.class, KnowledgeToggleDto.class,
        KnowledgeAddSessionParams.class, KnowledgeProgressParams.class,
        KnowledgeChangedParams.class,
        MemoryAddParams.class, MemoryDeleteParams.class,
        MemoryDeleteResult.class, MemoryEntryDto.class, MemoryExportParams.class,
        MemoryExportResult.class, MemoryToggleDto.class, MemoryToggleParams.class,
        MemoryChangedParams.class,
        MemoryListParams.class, MemoryListResult.class,
        MemoryUpdateParams.class,
        SkillDto.class, SkillsListParams.class, SkillsListResult.class,
        RpcRequest.class, RpcSuccess.class, RpcFailure.class, RpcError.class, RpcErrorData.class,
        InitializeParams.class, InitializeResult.class, ProviderSummaryDto.class,
        SessionStateDto.class, ShutdownResult.class,
        AnswerSaveParams.class, CompactionDto.class, ContextUsageDto.class, HistoryMessageDto.class,
        ModeSetParams.class, ModelListParams.class, ModelListResult.class, ModelStopParams.class,
        ModelSummaryDto.class,
        ModelSwitchParams.class, PrefixParams.class, ProviderListResult.class,
        ProviderSwitchParams.class, PurgeResult.class, RunningModelDto.class,
        ProviderChangedParams.class, ProviderDefinitionDto.class,
        ProviderDefinitionListResult.class, ProviderDeleteParams.class, ProviderDeleteResult.class,
        ProviderDraftDto.class, ProviderKindParams.class, ProviderModelDto.class,
        ProviderOverridesDto.class, ProviderPresetDto.class, ProviderOptionDto.class,
        ProviderOptionChoiceDto.class, EngineUsageDto.class,
        ProviderPresetListResult.class, ProviderSaveParams.class, ProviderTestParams.class,
        ProviderTestResultDto.class,
        RunningModelListResult.class, SavedAnswerDto.class, SessionDirectoryParams.class,
        SessionDeleteParams.class, SessionDeleteResult.class, SessionExportParams.class,
        SessionExportResult.class,
        ProjectInitResult.class,
        SessionHistoryParams.class, SessionHistoryResult.class, SessionListResult.class,
        SessionResumeParams.class, SessionStartParams.class, SessionSummaryDto.class,
        StoppedModelDto.class, ThinkingResult.class, ThinkingToggleParams.class, ToolCallDto.class,
        ToolListResult.class, ToolSummaryDto.class,
        LogParams.class, McpStatusParams.class, RpcNotification.class, TurnCancelParams.class,
        TurnCancelResult.class, TurnCompleteParams.class, TurnErrorParams.class,
        TurnSendParams.class, TurnSendResult.class, TurnTextParams.class, TurnToolCallParams.class,
        TurnToolResultParams.class, ApprovalRequestedParams.class, ApprovalRespondParams.class,
        ApprovalRespondResult.class, SessionModeChangedParams.class,
        WorkflowFile.class, WorkflowFileNode.class, WorkflowFilePosition.class,
        WorkflowRunFile.class, WorkflowRunFileNode.class, WorkflowRunEventLine.class,
        WorkflowRunFileAgent.class, WorkflowRunFileAgent.Definition.class,
        WorkflowReferenceParams.class, WorkflowValidateParams.class, WorkflowSaveParams.class,
        WorkflowDefinitionDto.class, WorkflowNodeDto.class, WorkflowPositionDto.class,
        WorkflowProblemDto.class, WorkflowSummaryDto.class, WorkflowListResult.class,
        WorkflowDto.class, WorkflowProblemsResult.class, WorkflowSavedResult.class,
        WorkflowDeletedResult.class, WorkflowRunStartParams.class, WorkflowRunIdParams.class,
        WorkflowRunResumeParams.class, WorkflowRunDecideParams.class, WorkflowRunStartResult.class,
        WorkflowRunIdResult.class, WorkflowRunCancelResult.class, WorkflowRunSummaryDto.class,
        WorkflowRunListResult.class,
        WorkflowNodeFailureDto.class, WorkflowNodeStateDto.class, WorkflowRunDto.class,
        WorkflowRunGetResult.class, WorkflowRunChangedParams.class, WorkflowRunEventParams.class,
        WorkflowToolResultDto.class, NewAgentArguments.class,
        AgentDefinitionDto.class, AgentProblemDto.class, AgentSummaryDto.class,
        AgentListResult.class, AgentDto.class, AgentReferenceParams.class,
        AgentValidateParams.class, AgentProblemsResult.class, AgentSaveParams.class,
        AgentSavedResult.class, AgentDeletedResult.class, AgentExportParams.class,
        AgentDocParams.class, AgentExportResult.class, AgentImportPreviewParams.class,
        AgentImportPreviewResult.class, AgentTakenDto.class, AgentParallelDto.class,
        AgentAutostartDto.class, SessionAgentHistoryParams.class, TurnAgentWaitingParams.class,
    };

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      for (Class<?> type : VALIDATED_PROPERTIES) {
        hints.reflection().registerType(type, MemberCategory.ACCESS_DECLARED_FIELDS,
            MemberCategory.INVOKE_DECLARED_METHODS, MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      }
      for (Class<?> type : TOOLS) {
        hints.reflection().registerType(type,
            MemberCategory.INVOKE_DECLARED_METHODS, MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      }
      // The schema of the tool is built from the fields and their annotations.
      hints.reflection().registerType(NewAgentArguments.class,
          MemberCategory.ACCESS_DECLARED_FIELDS);
      // README of an exported knowledge collection.
      hints.resources().registerPattern("knowledge/knowledge-export.md");
      new BindingReflectionHintsRegistrar().registerReflectionHints(hints.reflection(), JSON_TYPES);
    }
  }
}
