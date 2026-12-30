import type { AgentFeedbackReason } from '../../ai-chat/feedback';
import { useI18n } from '../../hooks/useI18n';
import { getToken } from '../../method/auth';
import { getLocalStorage } from '../../method/local-storage';
import type {
  AgentActionApproveItem,
  AgentActionSuggestionItem,
  AgentChatAcceptedData,
  AgentChatCancelParams,
  AgentChatConfirmData,
  AgentChatConfirmRequest,
  AgentChatConfirmResponse,
  AgentChatDoneData,
  AgentChatProgressData,
  AgentChatReconnectData,
  AgentChatReconnectParams,
  AgentChatResetData,
  AgentChatRunData,
  AgentChatStatusParams,
  AgentChatStatusResult,
  AgentChatStreamEvent,
  AgentChatStreamOptions,
  AgentChatStreamParams,
  AgentConversationDetail,
  AgentConversationPageResult,
  AgentConversationQueryRequest,
  AgentMcpConfigItem,
  AgentModelOption,
  SmartFocusParams,
} from '../../models/ai';
import type { CommonList, TableQueryParams } from '../../models/common';
import type { CordysAxios } from '../http/Axios';
import {
  AgentActionApproveConfirmUrl,
  AgentActionApproveIgnoreUrl,
  AgentActionApprovePageUrl,
  AgentActionSuggestionIgnoreUrl,
  AgentActionSuggestionPageUrl,
  AgentActionSuggestionSubmitUrl,
  AgentChatAttachmentsUrl,
  AgentChatBaseUrl,
  AgentChatCancelUrl,
  AgentChatInteractionsUrl,
  AgentChatReconnectUrl,
  AgentChatStatusUrl,
  AgentChatStreamUrl,
  AgentConversationDeleteUrl,
  AgentConversationDetailUrl,
  AgentConversationPageUrl,
  AgentConversationRenameUrl,
  AgentMcpConfigDeleteUrl,
  AgentMcpConfigImportUrl,
  AgentMcpConfigListUrl,
  AgentModelOptionsUrl,
  SmartAiSummaryRegenerateUrl,
  SmartAiSummaryUrl,
  SmartDataOverviewRegenerateUrl,
  SmartDataOverviewUrl,
} from '../requrls/ai';

interface SseBlock {
  event: string;
  data: string;
  id?: string;
}

interface AgentErrorEventData {
  runId?: string;
  error?: string;
  message?: string;
  code?: string;
  status?: string;
}

export class AgentChatConfirmExpiredError extends Error {
  constructor(readonly dialogId: string) {
    super(useI18n().t('aiChat.confirmExpired'));
  }
}

function getApiUrl(path: string): string {
  const baseUrl = String(import.meta.env.VITE_API_BASE_URL ?? '')
    .trim()
    .replace(/^['"]|['"]$/g, '')
    .replace(/^\/|\/$/g, '');

  return `${window.location.origin}${baseUrl ? `/${baseUrl}` : ''}${path}`;
}

// 请求头处理
function getAgentHeaders(): Record<string, string> {
  const currentLocale = localStorage.getItem('CRM-locale') || 'zh-CN';
  const token = getToken();
  const app = getLocalStorage<{ orgId?: string }>('app', true);
  const headers: Record<string, string> = {
    'Accept': 'text/event-stream',
    'Content-Type': 'application/json',
  };

  if (token) {
    const { sessionId, csrfToken } = token;

    return {
      ...headers,
      'X-AUTH-TOKEN': sessionId ?? '',
      'CSRF-TOKEN': csrfToken ?? '',
      'Accept-Language': currentLocale,
      ...(app?.orgId ? { 'Organization-Id': app.orgId } : {}),
    };
  }

  return headers;
}

// 拼接
function parseSseBlock(block: string): SseBlock {
  let event = 'message';
  let id: string | undefined;
  const data: string[] = [];

  block.split('\n').forEach((line) => {
    if (line.startsWith('id:')) {
      id = line.slice(3).trim();
      return;
    }

    if (line.startsWith('event:')) {
      event = line.slice(6).trim();
      return;
    }

    if (line.startsWith('data:')) {
      data.push(line.slice(5).replace(/^ /, ''));
    }
  });

  return {
    event,
    data: data.join('\n'),
    id,
  };
}

function getStreamError(data: string) {
  const { t } = useI18n();
  const fallback = t('common.operationFailed');

  try {
    const errorData = JSON.parse(data) as AgentErrorEventData;
    const message = errorData?.error || errorData?.message;
    return {
      runId: typeof errorData?.runId === 'string' ? errorData.runId.trim() : undefined,
      interrupted: errorData?.code === 'STREAM_INTERRUPTED',
      rejected: errorData?.code === 'REQUEST_REJECTED',
      errorMessage: typeof message === 'string' && message.trim() ? message : fallback,
      stopped: errorData?.code === 'STOPPED' || errorData?.status === 'stopped',
    };
  } catch {
    return { errorMessage: data || fallback };
  }
}

function getSseSequence(block: SseBlock): number | undefined {
  if (!block.id) {
    return undefined;
  }

  const sequence = Number(block.id);

  return Number.isSafeInteger(sequence) && sequence > 0 ? sequence : undefined;
}

function toStreamEvent(block: SseBlock): AgentChatStreamEvent | undefined {
  // 登记回执由 CRM 生成，不能将它的 id 作为 Cockpit 续接游标。
  if (block.event === 'accepted') {
    return { type: 'accepted', accepted: JSON.parse(block.data) as AgentChatAcceptedData, raw: block };
  }
  if (block.event === 'reset') {
    return { type: 'reset', reset: JSON.parse(block.data) as AgentChatResetData, raw: block };
  }

  const sequence = getSseSequence(block);

  if (block.event === 'reconnect') {
    return {
      type: 'reconnect',
      reconnect: JSON.parse(block.data) as AgentChatReconnectData,
      raw: block,
    };
  }

  if (block.event === 'run') {
    const run = JSON.parse(block.data) as AgentChatRunData;

    return {
      type: 'run',
      sequence,
      run,
      raw: block,
    };
  }

  if (block.event === 'progress') {
    const progress = JSON.parse(block.data) as AgentChatProgressData;

    return {
      type: 'progress',
      sequence,
      progress,
      raw: block,
    };
  }

  if (block.event === 'preview') {
    // 瞬时快照不参与正文拼接。无游标或损坏的快照直接跳过，仍等原终态。
    if (!sequence) return undefined;
    try {
      const snapshot = JSON.parse(block.data);
      if (typeof snapshot?.text !== 'string' || snapshot.text.length > 4096) return undefined;
      return { type: 'preview', sequence, content: snapshot.text };
    } catch {
      return undefined;
    }
  }

  if (block.event === 'chunk') {
    return {
      type: 'chunk',
      sequence,
      content: block.data,
      raw: block,
    };
  }

  if (block.event === 'confirm') {
    const confirm = JSON.parse(block.data) as AgentChatConfirmData;

    return {
      type: 'confirm',
      sequence,
      conversationId: confirm.conversationId,
      confirm,
      raw: block,
    };
  }

  if (block.event === 'error') {
    const error = getStreamError(block.data);
    return {
      type: 'error',
      // 查找原运行失败和主动停止时 SSE id 是会话号，不能作为后续重连的事件游标。
      sequence: error.runId && !error.stopped ? sequence : undefined,
      ...error,
      raw: block,
    };
  }

  if (block.event === 'done') {
    return {
      type: 'done',
      sequence,
      data: JSON.parse(block.data) as AgentChatDoneData,
      raw: block,
    };
  }

  return undefined;
}

async function* readAgentStream(
  reader: ReadableStreamDefaultReader<Uint8Array>,
  options: AgentChatStreamOptions
): AsyncIterable<AgentChatStreamEvent> {
  const decoder = new TextDecoder();
  let buffer = '';

  while (true) {
    // 逐块解码 SSE，须先处理上一块的缓冲区才能判断是否继续读取。
    // eslint-disable-next-line no-await-in-loop
    const result = await reader.read();
    buffer = (buffer + decoder.decode(result.value || new Uint8Array(), { stream: !result.done })).replace(
      /\r\n/g,
      '\n'
    );

    if (result.done && buffer.trim()) buffer += '\n\n';
    // 逐帧解析并交付，后面损坏的 run 不能使同一网络包中已完整的 accepted 丢失。
    let boundary = buffer.indexOf('\n\n');
    while (boundary >= 0) {
      if (options.signal?.aborted) return;
      const rawBlock = buffer.slice(0, boundary);
      buffer = buffer.slice(boundary + 2);
      const event = rawBlock.trim() ? toStreamEvent(parseSseBlock(rawBlock)) : undefined;
      if (event) {
        if (event.run) options.onRun?.(event.run.runId, event.run.conversationId);
        yield event;
        if (event.type === 'error' || event.type === 'done') return;
      }
      boundary = buffer.indexOf('\n\n');
    }

    if (result.done) {
      break;
    }
  }
}

async function* requestAgentStream(
  url: typeof AgentChatStreamUrl | typeof AgentChatReconnectUrl,
  params: AgentChatStreamParams | AgentChatReconnectParams,
  options: AgentChatStreamOptions
): AsyncIterable<AgentChatStreamEvent> {
  let body: ReadableStream<Uint8Array> | null = null;
  let reader: ReadableStreamDefaultReader<Uint8Array> | undefined;
  try {
    const response = await fetch(getApiUrl(url), {
      method: 'POST',
      headers: getAgentHeaders(),
      credentials: 'include',
      redirect: 'error',
      body: JSON.stringify(params),
      signal: options.signal,
    });
    body = response.body;

    // 网关超时、冲突和上游异常时创建请求可能已生效，按首帧前断流只读核对原请求。
    if (url === AgentChatStreamUrl && (response.status >= 500 || [408, 409, 499].includes(response.status))) {
      return;
    }
    if (!response.ok) {
      const { t } = useI18n();
      throw new Error((await response.text()) || `${t('common.operationFailed')}：${response.status}`);
    }
    if (!body || !response.headers.get('Content-Type')?.startsWith('text/event-stream')) {
      throw new Error(useI18n().t('common.operationFailed'));
    }

    reader = body.getReader();
    // 流关闭可能是中途断开，只有服务端的 done 事件才能表示完成。
    yield* readAgentStream(reader, options);
  } catch (error) {
    if (!options.signal?.aborted) throw error;
  } finally {
    // 提前退出、回调失败或协议错误只关闭当前 HTTP 响应，不中止服务端运行。
    try {
      await (reader ?? body)?.cancel();
    } catch {
      // 断流或已中止时取消可能失败，保留原始异常。
    } finally {
      reader?.releaseLock();
    }
  }
}

export default function useAiApi(CDR: CordysAxios) {
  function streamAgentChat(params: AgentChatStreamParams, options: AgentChatStreamOptions = {}) {
    return requestAgentStream(AgentChatStreamUrl, params, options);
  }

  function reconnectAgentChat(params: AgentChatReconnectParams, options: AgentChatStreamOptions = {}) {
    return requestAgentStream(AgentChatReconnectUrl, params, options);
  }

  function cancelAgentChat(data: AgentChatCancelParams) {
    return CDR.post<void>({ url: AgentChatCancelUrl, data });
  }

  async function getAgentChatStatus({ requestIds }: AgentChatStatusParams): Promise<AgentChatStatusResult> {
    // 后端每批最多 100 条。同一路径的并发请求会被 Axios 取消，按批次依次查询。
    const batchSize = 100;
    const statuses: AgentChatStatusResult = {};
    for (let offset = 0; offset < requestIds.length; offset += batchSize) {
      const batch = requestIds.slice(offset, offset + batchSize);
      // eslint-disable-next-line no-await-in-loop
      const result = await CDR.post<AgentChatStatusResult>({ url: AgentChatStatusUrl, data: { requestIds: batch } });
      Object.assign(statuses, result);
    }
    return statuses;
  }

  async function confirmAgentChat(dialogId: string, request: AgentChatConfirmRequest) {
    const result = await CDR.post<AgentChatConfirmResponse>({
      url: `${AgentChatInteractionsUrl}/${encodeURIComponent(dialogId)}/response`,
      data: request,
    });
    // 只有当前交互的明确回执才能关闭确认窗口。空响应或其他交互的回执应允许重试。
    if (result?.dialogId !== dialogId) throw new Error(useI18n().t('common.operationFailed'));
    if (result.success !== true) {
      // 旧版 CRM 未返回 expired 时才按原回执判断。
      const expired = result.expired === true || (result.expired === undefined && result.errorMessage === '交互已失效');
      if (result.success === false && expired) {
        throw new AgentChatConfirmExpiredError(dialogId);
      }
      throw new Error(result.errorMessage || useI18n().t('common.operationFailed'));
    }
  }

  function likeAgentChat(runId: string) {
    return CDR.post<void>({ url: `${AgentChatBaseUrl}/${runId}/like` });
  }

  function dislikeAgentChat(runId: string, data: { reasons: AgentFeedbackReason[]; description?: string }) {
    return CDR.post<void>({ url: `${AgentChatBaseUrl}/${runId}/dislike`, data });
  }

  function cancelAgentChatFeedback(runId: string) {
    return CDR.post<void>({ url: `${AgentChatBaseUrl}/${runId}/feedback/cancel` });
  }

  function getAgentConversationPage(data: AgentConversationQueryRequest) {
    return CDR.post<AgentConversationPageResult>({ url: AgentConversationPageUrl, data });
  }

  function getAgentConversationDetail(conversationId: string) {
    return CDR.get<AgentConversationDetail>({ url: `${AgentConversationDetailUrl}/${conversationId}` });
  }

  function deleteAgentConversation(conversationId: string) {
    return CDR.delete<void>({ url: `${AgentConversationDeleteUrl}/${conversationId}` });
  }

  function renameAgentConversation(conversationId: string, data: { title: string }) {
    return CDR.put<void>({
      url: `${AgentConversationRenameUrl}/${conversationId}`,
      data,
    });
  }

  function uploadAgentChatFile(files: File[]) {
    return CDR.uploadFile<{ data: string[] }>({ url: AgentChatAttachmentsUrl }, { fileList: files }, 'files', true);
  }

  function getAgentMcpConfigList() {
    return CDR.get<AgentMcpConfigItem[]>({ url: AgentMcpConfigListUrl });
  }

  function getAgentModelOptions() {
    return CDR.get<AgentModelOption[]>({ url: AgentModelOptionsUrl });
  }

  function importAgentMcpConfig(file: File) {
    return CDR.uploadFile({ url: AgentMcpConfigImportUrl }, { fileList: [file] }, 'file');
  }

  function deleteAgentMcpConfig(id: string) {
    return CDR.delete<void>({ url: `${AgentMcpConfigDeleteUrl}/${id}` });
  }

  function getSmartDataOverview() {
    return CDR.post<string>({ url: SmartDataOverviewUrl });
  }

  function regenerateSmartDataOverview() {
    return CDR.post<string>({ url: SmartDataOverviewRegenerateUrl, data: {} });
  }

  function getSmartAiSummary() {
    return CDR.post<string>({ url: SmartAiSummaryUrl });
  }

  function regenerateSmartAiSummary(data: SmartFocusParams) {
    return CDR.post<string>({ url: SmartAiSummaryRegenerateUrl, data });
  }

  function getAgentActionSuggestionPage(data: TableQueryParams) {
    return CDR.post<CommonList<AgentActionSuggestionItem>>({ url: AgentActionSuggestionPageUrl, data });
  }

  function ignoreAgentActionSuggestion(id: string) {
    return CDR.post<void>({ url: `${AgentActionSuggestionIgnoreUrl}/${id}` });
  }

  function submitAgentActionSuggestion(id: string, label: string) {
    return CDR.post<void>({ url: `${AgentActionSuggestionSubmitUrl}/${id}`, data: { label } });
  }

  function getAgentActionApprovePage(data: TableQueryParams) {
    return CDR.post<CommonList<AgentActionApproveItem>>({ url: AgentActionApprovePageUrl, data });
  }

  function ignoreAgentActionApprove(id: string) {
    return CDR.post<void>({ url: `${AgentActionApproveIgnoreUrl}/${id}` });
  }

  function confirmAgentActionApprove(id: string) {
    return CDR.post<void>({ url: `${AgentActionApproveConfirmUrl}/${id}` });
  }

  return {
    streamAgentChat,
    reconnectAgentChat,
    getAgentChatStatus,
    cancelAgentChat,
    confirmAgentChat,
    likeAgentChat,
    dislikeAgentChat,
    cancelAgentChatFeedback,
    getAgentConversationPage,
    getAgentConversationDetail,
    deleteAgentConversation,
    renameAgentConversation,
    uploadAgentChatFile,
    getAgentModelOptions,
    getAgentMcpConfigList,
    importAgentMcpConfig,
    deleteAgentMcpConfig,
    getSmartDataOverview,
    regenerateSmartDataOverview,
    getSmartAiSummary,
    regenerateSmartAiSummary,
    getAgentActionSuggestionPage,
    ignoreAgentActionSuggestion,
    submitAgentActionSuggestion,
    getAgentActionApprovePage,
    ignoreAgentActionApprove,
    confirmAgentActionApprove,
  };
}
