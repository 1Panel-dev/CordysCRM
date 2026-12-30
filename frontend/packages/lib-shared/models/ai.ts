import type { CommonList, TableQueryParams } from './common';

export const aiEntityTypes = [
  'customer',
  'contact',
  'opportunity',
  'contract',
  'lead',
  'followRecord',
  'followPlan',
] as const;
export type AiEntityType = (typeof aiEntityTypes)[number];

export interface AiReference {
  type: AiEntityType;
  id: string;
  name: string;
}

export type AiAnswerSource = Pick<AiReference, 'type' | 'id'>;

type AiFilterValue = string | number | boolean;

export interface AiFilterCondition {
  name: string;
  operator: string;
  value?: AiFilterValue | AiFilterValue[];
}

export interface AiPageContext {
  page: string;
  record?: AiReference;
  selected?: AiReference[];
  viewId?: string;
  keyword?: string;
  listFilter?: {
    all: AiFilterCondition[];
    and?: AiFilterCondition[];
    any: AiFilterCondition[];
    incomplete?: boolean;
  };
  filters?: string;
}

export interface AiBusinessContext extends Partial<AiPageContext> {
  references?: AiReference[];
}

export interface AgentChatStreamParams {
  context?: AiBusinessContext;
  message: string;
  richAnswer?: boolean;
  answerPreview?: boolean;
  conversationId?: string;
  /** 请求级幂等键（本轮唯一）。用于未产生 runId 前定位取消与保存兜底。 */
  requestId: string;
  modelId?: string;
  mcpIds?: string[];
  attachmentIds?: string[];
  picIds?: string[];
}

export interface AgentChatReconnectParams {
  /** 首个 run 帧未到达时省略，按原 requestId 从序号 0 只读恢复。 */
  conversationId?: string;
  requestId: string;
  lastSequence: number;
  answerPreview?: boolean;
}

export interface AgentChatStatusParams {
  requestIds: string[];
}

export type AgentChatStatusResult = Record<string, boolean>;

export interface AgentStatusParams {
  id: string;
  enable: boolean;
}

export interface AgentModelOption {
  id: string;
  name: string;
  scope: 'SYSTEM' | 'USER';
  defaultModel: boolean;
}

export interface SmartFocusParams {
  focus: string;
}

export interface AgentChatStreamOptions {
  signal?: AbortSignal; // 浏览器侧中断连接
  onRun?: (runId: string, conversationId?: string) => void;
}

export interface AgentChatCancelParams {
  conversationId?: string;
  runId?: string;
  /** 请求级幂等键（本轮唯一）。runId 未产生时用于按 requestId 取消。 */
  requestId: string;
}

/** 仅表示本轮请求已登记，运行号和事件游标由后续 run 帧提供。 */
export interface AgentChatAcceptedData {
  requestId: string;
  conversationId: string;
}

export interface AgentChatResetData extends AgentChatAcceptedData {
  runId: string;
}

export interface AgentChatRunData {
  conversationId: string;
  runId: string;
  userMessageId?: string;
  assistantMessageId?: string;
}

export interface AgentChatConfirmData {
  dialogId: string;
  writeId?: string;
  previewVersion?: number;
  expiresAt?: number;
  conversationId?: string;
  orgId?: string;
  userId?: string;
  confirmation?: boolean;
  module?: string;
  values?: Record<string, unknown>;
  items: AgentChatConfirmItem[];
  createdAt?: number;
}

export interface AgentChatConfirmRequest {
  outcome: 'ANSWERED' | 'CONFIRMED' | 'CANCELLED';
  answers: Record<string, string | string[]>;
  writeId?: string;
  previewVersion?: number;
}

export interface AgentChatConfirmResponse {
  dialogId: string;
  success: boolean;
  expired?: boolean;
  errorMessage?: string;
}

export interface AgentChatConfirmItem {
  prompt: string;
  title: string;
  hint?: string;
  selectionType: 'SINGLE' | 'MULTIPLE';
  options?: AgentChatConfirmOption[];
  textInput?: boolean;
}

export interface AgentChatConfirmOption {
  label: string;
  description?: string;
  value: string;
}

export interface AgentChatProgressData {
  schemaVersion?: number;
  sequence: number;
  actionId: string;
  actionTitle?: string;
  stage: string;
  status: string;
  title: string;
  description?: string;
  timestamp?: number | string;
  durationMs?: number;
  details?: {
    input?: string;
    output?: string;
    [key: string]: unknown;
  };
}

export interface AgentChatDoneData {
  state?: string;
  richAnswer?: boolean;
  retryUnsafe?: boolean;
  sources?: AiAnswerSource[];
  runId?: string;
  output?: number;
  conversationId?: string;
  input?: number;
  assistantMessageId?: string;
  totalTokens?: number; // Tokens 消耗
}

export interface AgentChatReconnectData {
  finished: boolean;
}

export interface AgentChatStreamEvent {
  type: 'accepted' | 'reconnect' | 'reset' | 'run' | 'progress' | 'preview' | 'chunk' | 'confirm' | 'error' | 'done';
  sequence?: number;
  content?: string;
  conversationId?: string;
  runId?: string;
  accepted?: AgentChatAcceptedData;
  reset?: AgentChatResetData;
  reconnect?: AgentChatReconnectData;
  run?: AgentChatRunData;
  progress?: AgentChatProgressData;
  confirm?: AgentChatConfirmData;
  data?: AgentChatDoneData;
  errorMessage?: string;
  interrupted?: boolean;
  rejected?: boolean;
  stopped?: boolean;
  raw?: unknown;
}

export type AgentConversationQueryRequest = TableQueryParams;

export interface AgentConversationItem {
  id: string;
  createUser?: string;
  updateUser?: string;
  createTime?: number;
  updateTime?: number;
  organizationId?: string;
  userId?: string;
  title: string;
  localPending?: boolean;
}

export type AgentConversationPageResult = CommonList<AgentConversationItem>;

export type AgentConversationMessageStatus = 'done' | 'stopped' | 'failed';

export interface AgentConversationMessage {
  id: string;
  createUser?: string;
  updateUser?: string;
  createTime?: number;
  updateTime?: number;
  content: string;
  inputTokens?: number | null;
  outputTokens?: number | null;
  totalTokens?: number | null;
  organizationId?: string;
  role: 'USER' | 'ASSISTANT';
  conversationId: string;
  runId?: string;
  helpful?: boolean | null;
  status?: AgentConversationMessageStatus;
}

export interface AgentConversationDetail {
  messages: AgentConversationMessage[];
  conversation: AgentConversationItem;
}

export interface AgentMcpConfigItem {
  id: string;
  name: string;
  description?: string;
}

export interface AgentActionSuggestionItem {
  id: string;
  organizationId?: string;
  createTime?: number;
  summary?: string;
  createUser?: string;
  content?: string;
  topic?: string;
  userId?: string;
  actions?: string;
  priority?: number;
}

export interface AgentActionApproveItem {
  id: string;
  summary?: string;
  topic?: string;
  createUser?: string;
  type?: string;
  userId?: string;
  organizationId?: string;
  createTime?: number;
  content?: string;
}
