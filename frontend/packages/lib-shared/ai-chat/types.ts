import type {
  AgentChatConfirmData,
  AgentChatProgressData,
  AiAnswerSource,
  AiBusinessContext,
} from '@lib/shared/models/ai';
import type { UIMessage, UITools } from 'ai';

export type { AiAnswerSource };

export interface AiChatError {
  message: string;
}

// 附件的粗粒度类型，用于决定默认图标、预览方式等
export type AiFileKind = 'file' | 'image';

export type AiChatAttachmentStatus = 'uploading' | 'done' | 'error';
export type AiChatFinishReason = 'completed' | 'stopped' | 'failed' | 'interrupted';

// 附件
export interface AiChatAttachment {
  id: string;
  name: string;
  url?: string;
  mimeType?: string;
  size?: number;
  kind?: AiFileKind;
  status?: AiChatAttachmentStatus;
  metadata?: Record<string, unknown>;
}

// mcp
export interface AiChatMcp {
  id: string;
  name: string;
  description?: string;
}

export type AiChatModelSource = 'personal' | 'system';

export interface AiChatModel {
  id: string;
  name: string;
  source: AiChatModelSource;
}

export interface AiChatMeta {
  context?: AiBusinessContext;
  richAnswer?: boolean;
  retryUnsafe?: boolean;
  sources?: AiAnswerSource[];
  model?: AiChatModel;
  mcps?: AiChatMcp[];
  attachments?: AiChatAttachment[];
  tokens?: number;
  runId?: string;
  startedAt?: number;
  duration?: number;
  finishReason?: AiChatFinishReason;
  helpful?: boolean;
}

export type AiChatDataParts = {
  error: AiChatError;
  confirm: AgentChatConfirmData;
  progress: AgentChatProgressData;
  preview: string;
  reset: 'all' | 'answer';
};

export type AiChatMessage = UIMessage<AiChatMeta, AiChatDataParts, UITools>;

export type AiChatMessagePart = AiChatMessage['parts'][number];

/**
 * 发送选项。
 */
export interface AiChatSendOptions {
  context?: AiBusinessContext;
  model?: AiChatModel;
  mcps?: AiChatMcp[];
}

/**
 * Composer 提交给 Runtime 的输入载荷。
 */
export interface AiChatSubmitPayload {
  content?: string;
  attachments?: AiChatAttachment[];
  options?: AiChatSendOptions;
}

export type AiComposerSubmitPayload = AiChatSubmitPayload & {
  content: string;
};
