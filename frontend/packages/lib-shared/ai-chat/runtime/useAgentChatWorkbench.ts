import { computed, ref, shallowReactive, watch } from 'vue';

import { useI18n } from '../../hooks/useI18n';
import type { AiChatAttachment, AiChatMessage } from '../types';
import toAiChatMessage from '../utils/conversation';
import { getAiChatMessageText } from '../utils/message';
import createAgentChatTransport, { isUnconfirmedStreamError } from './createAgentChatTransport';
import createAiChatRuntime from './createAiChatRuntime';
import type { AiChatRuntime } from './types';
import type {
  AgentChatConfirmData,
  AgentChatConfirmRequest,
  AgentChatReconnectParams,
  AgentChatStreamEvent,
  AgentChatStreamParams,
  AgentConversationDetail,
  AgentConversationItem,
  AgentConversationPageResult,
} from '@lib/shared/models/ai';

interface AgentChatWorkbenchApis {
  streamAgentChat: (
    data: AgentChatStreamParams,
    options: {
      signal?: AbortSignal;
      onSession: (sessionId: string, conversationId?: string) => void;
    }
  ) => AsyncIterable<AgentChatStreamEvent>;
  reconnectAgentChat: (
    data: AgentChatReconnectParams,
    options: {
      signal?: AbortSignal;
      onSession?: (sessionId: string, conversationId?: string) => void;
    }
  ) => AsyncIterable<AgentChatStreamEvent>;
  getAgentChatStatus: (data: { requestIds: string[] }) => Promise<Record<string, boolean>>;
  cancelAgentChat: (data: { conversationId?: string; sessionId?: string; requestId: string }) => Promise<unknown>;
  confirmAgentChat: (dialogId: string, request: AgentChatConfirmRequest) => Promise<unknown>;
  getAgentConversationPage: (data: {
    current: number;
    pageSize: number;
    keyword?: string;
  }) => Promise<AgentConversationPageResult>;
  getAgentConversationDetail: (conversationId: string) => Promise<AgentConversationDetail>;
  deleteAgentConversation: (conversationId: string) => Promise<unknown>;
  renameAgentConversation: (conversationId: string, data: { title: string }) => Promise<unknown>;
}

interface UseAgentChatWorkbenchOptions {
  historyPageSize?: number;
  apis: AgentChatWorkbenchApis;
  onError?: (error: Error) => void;
}

type ConversationStreamStatus = 'idle' | 'streaming' | 'disconnected' | 'reconnecting' | 'done' | 'error' | 'cancelled';

interface ConversationStreamSession {
  // 本轮发送的请求级幂等键，用于未产生 runId 前的取消定位与保存兜底
  requestId: string;
  // 仅当前请求的 accepted 能确认会话归属，续聊沿用的会话号本身不能证明已登记。
  accepted: boolean;
  lastSequence: number;
  pendingInteraction?: { dialogId: string; before: number };
  status: ConversationStreamStatus;
  pendingDisconnect: boolean;
  reconnectVersion: number;
  activeReconnectVersion?: number;
  reconnectAbortController?: AbortController;
}

interface ConversationRuntimeEntry {
  // key 用来标识一次前端会话实例。新会话还没有 conversationId 时，也需要一个稳定 key
  key: string;
  conversationId: string;
  sessionId: string;
  streamSession: ConversationStreamSession;
  runtime: AiChatRuntime;
}

function createStreamSession(status: ConversationStreamStatus = 'idle'): ConversationStreamSession {
  return {
    requestId: '',
    accepted: false,
    lastSequence: 0,
    status,
    pendingDisconnect: false,
    reconnectVersion: 0,
    activeReconnectVersion: undefined,
    reconnectAbortController: undefined,
  };
}

function createChatRequestId(): string {
  return `req_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

function waitForRecovery(delay: number, signal?: AbortSignal): Promise<void> {
  if (signal?.aborted) return Promise.resolve();
  return new Promise((resolve) => {
    let timer: number;
    function finish() {
      window.clearTimeout(timer);
      signal?.removeEventListener('abort', finish);
      resolve();
    }
    timer = window.setTimeout(finish, delay);
    signal?.addEventListener('abort', finish, { once: true });
  });
}

// 创建运行与预建会话可能稍晚于首次查询。只重查原请求，HTTP 拒绝、已定位运行和停止均不重试。
async function* lookupOriginalRun(
  open: () => AsyncIterable<AgentChatStreamEvent>,
  isCurrent: () => boolean,
  signal?: AbortSignal
): AsyncIterable<AgentChatStreamEvent> {
  const delays = [400, 1600];
  for (let attempt = 0; attempt <= delays.length; attempt++) {
    let retry = false;
    // 每次只持有一条连接，退出循环释放旧订阅后才能发起下次查询。
    // eslint-disable-next-line no-restricted-syntax, no-await-in-loop
    for await (const event of open()) {
      if (isUnconfirmedStreamError(event) && attempt < delays.length && isCurrent()) {
        retry = true;
        break;
      }
      yield event;
    }
    if (!retry) return;
    // eslint-disable-next-line no-await-in-loop
    await waitForRecovery(delays[attempt], signal);
    if (!isCurrent()) return;
  }
}

function getAttachmentId(attachment: AiChatAttachment): string {
  const fileId = attachment.metadata?.fileId;

  return typeof fileId === 'string' ? fileId : attachment.id;
}

function getAttachmentIds(attachments: AiChatAttachment[] = []): string[] {
  return attachments
    .filter((attachment) => attachment.kind !== 'image')
    .map(getAttachmentId)
    .filter(Boolean);
}

function getPicIds(attachments: AiChatAttachment[] = []): string[] {
  return attachments
    .filter((attachment) => attachment.kind === 'image')
    .map(getAttachmentId)
    .filter(Boolean);
}

export default function useAgentChatWorkbench(options: UseAgentChatWorkbenchOptions) {
  const activeEntry = ref<ConversationRuntimeEntry>();
  const runtime = computed(() => activeEntry.value?.runtime);
  const activeHistoryId = computed(() => activeEntry.value?.conversationId ?? '');
  const activeRuntimeKey = computed(() => activeEntry.value?.key ?? '');
  const historyItems = ref<AgentConversationItem[]>([]);
  const historyLoading = ref(false);
  const historyLoadFailed = ref(false);
  const historyNoMore = ref(true);
  const historyKeyword = ref('');
  const historyCurrent = ref(1);
  const pendingConfirm = computed(() => runtime.value?.state.pendingConfirm.value);
  const loading = computed(() => Boolean(runtime.value?.state.loading.value));
  const historyPageSize = options.historyPageSize ?? 20;
  // 同一个页面内允许多个会话同时存在；切走运行中会话时只断开前端 SSE，后端任务继续跑。
  const runtimeEntries = new Map<string, ConversationRuntimeEntry>();
  const runningHistoryIds = ref<string[]>([]);
  let newConversationIndex = 0;
  let runningStatusPollTimer: number | undefined;
  let runningStatusPolling = false;
  let historyRefreshTimer: number | undefined;
  let historyRequestVersion = 0;
  let pendingHistoryOpen: { conversationId: string } | undefined;

  function getUniqueRuntimeEntries(): ConversationRuntimeEntry[] {
    return Array.from(new Set(runtimeEntries.values()));
  }

  function isEntryRunning(entry: ConversationRuntimeEntry): boolean {
    return ['streaming', 'disconnected', 'reconnecting'].includes(entry.streamSession.status);
  }

  function updateEntrySequence(entry: ConversationRuntimeEntry, event: AgentChatStreamEvent): void {
    if (typeof event.sequence === 'number' && event.sequence > entry.streamSession.lastSequence) {
      entry.streamSession.lastSequence = event.sequence;
    }
  }

  function abortEntryReconnect(entry: ConversationRuntimeEntry): void {
    entry.streamSession.reconnectAbortController?.abort();
    entry.streamSession.reconnectAbortController = undefined;
    entry.streamSession.activeReconnectVersion = undefined;
  }

  function getDisconnectedRunningEntries(): ConversationRuntimeEntry[] {
    return getUniqueRuntimeEntries().filter(
      ({ sessionId, conversationId, streamSession }) =>
        conversationId && (sessionId || streamSession.accepted) && streamSession.status === 'disconnected'
    );
  }

  function touchRuntimeEntries(): void {
    runningHistoryIds.value = getUniqueRuntimeEntries()
      .filter((entry) => entry.conversationId && isEntryRunning(entry))
      .map((entry) => entry.conversationId);
  }

  async function disconnectEntryStream(entry?: ConversationRuntimeEntry): Promise<void> {
    if (!entry || !['streaming', 'disconnected', 'reconnecting'].includes(entry.streamSession.status)) {
      return;
    }

    abortEntryReconnect(entry);

    // 切走时等本轮 accepted 再释放连接，旧服务端则等 run。重新打开只查原请求。
    if (!entry.sessionId && !entry.streamSession.accepted && entry.streamSession.status === 'streaming') {
      entry.streamSession.pendingDisconnect = true;
      entry.streamSession.reconnectVersion += 1;
      return;
    }

    entry.streamSession.status = 'disconnected';
    entry.streamSession.reconnectVersion += 1;
    touchRuntimeEntries();

    await entry.runtime.disconnectStream();
  }

  function switchActiveEntry(entry: ConversationRuntimeEntry): void {
    pendingHistoryOpen = undefined;
    if (activeEntry.value && activeEntry.value !== entry) {
      disconnectEntryStream(activeEntry.value);
    }

    entry.streamSession.pendingDisconnect = false;
    activeEntry.value = entry;
  }

  function cacheRuntimeEntry(entry: ConversationRuntimeEntry): void {
    // 同一个 entry 会同时按临时 key 和 conversationId 缓存：
    // 1. 临时 key 负责新会话未落库前的 Provider remount。
    // 2. conversationId 负责点击历史会话时复用正在运行的 runtime。
    runtimeEntries.set(entry.key, entry);

    if (entry.conversationId) {
      runtimeEntries.set(entry.conversationId, entry);
    }

    touchRuntimeEntries();
  }

  function getRuntimeHistoryTitle(entry: ConversationRuntimeEntry): string {
    const firstUserMessage = entry.runtime.state.messages.value.find((message) => message.role === 'user');
    const title = firstUserMessage ? getAiChatMessageText(firstUserMessage, ' ').trim() : '';

    return title || entry.conversationId;
  }

  function toRuntimeHistoryItem(entry: ConversationRuntimeEntry): AgentConversationItem {
    return {
      id: entry.conversationId,
      title: getRuntimeHistoryTitle(entry),
      localPending: true,
    };
  }

  function getLocalRunningHistoryItems(): AgentConversationItem[] {
    return getUniqueRuntimeEntries()
      .filter((entry) => entry.conversationId && isEntryRunning(entry))
      .map(toRuntimeHistoryItem);
  }

  function mergeLocalRunningHistoryItems(list: AgentConversationItem[]): AgentConversationItem[] {
    const mergedList = [...list];

    getLocalRunningHistoryItems().forEach((item) => {
      if (!mergedList.some((historyItem) => historyItem.id === item.id)) {
        mergedList.unshift(item);
      }
    });

    return mergedList;
  }

  function mergeHistoryItems(
    currentList: AgentConversationItem[],
    nextList: AgentConversationItem[]
  ): AgentConversationItem[] {
    return [...currentList, ...nextList].reduce<AgentConversationItem[]>((result, item) => {
      const index = result.findIndex((historyItem) => historyItem.id === item.id);

      if (index === -1) {
        result.push(item);
      } else if (result[index].localPending && !item.localPending) {
        result[index] = item;
      }

      return result;
    }, []);
  }

  function upsertRuntimeHistoryItem(entry: ConversationRuntimeEntry): void {
    if (!entry.conversationId || !isEntryRunning(entry)) {
      return;
    }

    // SSE 返回 conversationId 后，历史列表需要立刻出现这一项并显示 loading。
    const item = toRuntimeHistoryItem(entry);

    if (historyItems.value.some((historyItem) => historyItem.id === item.id)) {
      historyItems.value = historyItems.value.map((historyItem) =>
        historyItem.id === item.id ? { ...historyItem, title: historyItem.title || item.title } : historyItem
      );
      return;
    }

    historyItems.value = [item, ...historyItems.value];
  }

  async function loadHistory(loadOptions: { reset?: boolean; keyword?: string } = {}): Promise<void> {
    const reset = loadOptions.reset ?? false;

    if (historyLoading.value && !reset) {
      return;
    }

    if (typeof loadOptions.keyword === 'string') {
      historyKeyword.value = loadOptions.keyword;
    }

    if (reset) {
      historyCurrent.value = 1;
      historyNoMore.value = false;
    }

    // 抽屉打开、搜索、首屏加载可能重叠。被替代的请求不能提前解锁并再次触发触底加载。
    const version = ++historyRequestVersion;
    const current = historyCurrent.value;
    historyLoading.value = true;
    historyLoadFailed.value = false;

    try {
      const res = await options.apis.getAgentConversationPage({
        current,
        pageSize: historyPageSize,
        keyword: historyKeyword.value || undefined,
      });
      if (version !== historyRequestVersion) return;
      const page = res.list ?? [];
      const list = mergeLocalRunningHistoryItems(page);

      historyItems.value = current === 1 ? list : mergeHistoryItems(historyItems.value, list);
      // 分页只看服务端返回的页，不把本地运行中的会话或跨页去重计入总数。
      historyNoMore.value = page.length < historyPageSize || current * historyPageSize >= res.total;
      historyCurrent.value = current + 1;
    } catch (error) {
      if (version !== historyRequestVersion) return;
      historyLoadFailed.value = true;
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      if (version === historyRequestVersion) historyLoading.value = false;
    }
  }

  function scheduleHistoryRefresh(): void {
    if (historyRefreshTimer) {
      window.clearTimeout(historyRefreshTimer);
    }

    historyRefreshTimer = window.setTimeout(() => {
      historyRefreshTimer = undefined;
      loadHistory({ reset: true });
    }, 400);
  }

  async function reconnectRuntimeEntry(entry: ConversationRuntimeEntry): Promise<void> {
    if (
      !entry.streamSession.requestId ||
      entry.streamSession.status !== 'disconnected' ||
      activeEntry.value !== entry
    ) {
      return;
    }

    abortEntryReconnect(entry);
    const reconnectVersion = entry.streamSession.reconnectVersion + 1;
    const reconnectAbortController = new AbortController();

    entry.streamSession.reconnectVersion = reconnectVersion;
    entry.streamSession.activeReconnectVersion = reconnectVersion;
    entry.streamSession.reconnectAbortController = reconnectAbortController;
    entry.streamSession.status = 'reconnecting';
    touchRuntimeEntries();

    try {
      await entry.runtime.resumeStream();
    } catch (error) {
      if (entry.streamSession.reconnectVersion !== reconnectVersion) {
        return;
      }

      entry.streamSession.status = 'disconnected';
      options.onError?.(error instanceof Error ? error : new Error(String(error)));
    } finally {
      if (entry.streamSession.reconnectVersion === reconnectVersion) {
        if (entry.streamSession.reconnectAbortController === reconnectAbortController) {
          abortEntryReconnect(entry);
        }
        touchRuntimeEntries();
      }
    }
  }

  // 首帧前查询也可能暂时不可用。重新打开时移除本轮中断占位，保留用户消息，再查同一个请求。
  function resumeOnOpen(entry: ConversationRuntimeEntry): boolean {
    const { streamSession, runtime: target } = entry;
    // 后台轮询可能先发现已归档。仍须按请求号找回 runId，再用本轮消息核对详情。
    if (streamSession.status === 'done' && streamSession.accepted && !entry.sessionId) {
      streamSession.status = 'disconnected';
    }
    if (streamSession.status === 'error' && streamSession.requestId && !entry.sessionId) {
      const messages = target.state.messages.value;
      const last = messages.at(-1);
      if (last?.role === 'assistant' && last.metadata?.finishReason === 'interrupted' && last.metadata.retryUnsafe) {
        target.reset(messages.slice(0, -1), { keepDraft: true });
        streamSession.status = 'disconnected';
      }
    }
    if (streamSession.status !== 'disconnected') return false;
    reconnectRuntimeEntry(entry);
    return true;
  }

  async function loadHistoryConversationIntoEntry(
    entry: ConversationRuntimeEntry,
    isCurrent?: () => boolean
  ): Promise<'restored' | 'pending' | 'stale'> {
    const { requestId, reconnectVersion } = entry.streamSession;
    const { conversationId, sessionId } = entry;
    if (!conversationId || (requestId && !sessionId)) return 'stale';
    const detail = await options.apis.getAgentConversationDetail(conversationId);
    // 请求详情期间可能已开始新一轮或重新订阅，迟到的结果不能重置新流。
    if (
      entry.streamSession.requestId !== requestId ||
      entry.streamSession.reconnectVersion !== reconnectVersion ||
      entry.sessionId !== sessionId ||
      entry.conversationId !== conversationId ||
      runtimeEntries.get(entry.key) !== entry ||
      runtimeEntries.get(conversationId) !== entry ||
      isCurrent?.() === false ||
      detail.conversation?.id !== conversationId ||
      !Array.isArray(detail.messages) ||
      detail.messages.some((message) => message.conversationId !== conversationId)
    ) {
      return 'stale';
    }
    // 会话可能已创建，但本轮消息还在异步保存。保留本地回答和断点，直到详情包含本轮回答。
    if (sessionId && !detail.messages.some((message) => message.role === 'ASSISTANT' && message.runId === sessionId)) {
      // 非当前会话的状态轮询只核对了保存标记，还没有读到回答。切回来时仍需核对详情。
      if (entry.streamSession.status === 'done' && !entry.runtime.state.messages.value.at(-1)?.metadata?.finishReason) {
        entry.streamSession.status = 'disconnected';
        touchRuntimeEntries();
      }
      return 'pending';
    }
    const messages = detail.messages.map(toAiChatMessage);

    entry.runtime.reset(messages, { keepDraft: true });
    entry.streamSession.status = 'done';
    entry.streamSession.lastSequence = 0;
    entry.streamSession.pendingInteraction = undefined;
    touchRuntimeEntries();
    return 'restored';
  }

  async function pollDisconnectedRunningEntries(): Promise<void> {
    if (runningStatusPolling) return;
    const entries = getDisconnectedRunningEntries();
    if (!entries.length) return;

    runningStatusPolling = true;
    try {
      const requestIds = entries.map((entry) => entry.streamSession.requestId);
      const statusMap = await options.apis.getAgentChatStatus({ requestIds });
      const finished = entries.filter(
        ({ streamSession }, index) =>
          streamSession.status === 'disconnected' &&
          streamSession.requestId === requestIds[index] &&
          statusMap[requestIds[index]] === true
      );
      if (!finished.length) return;
      const current = activeEntry.value;
      finished.forEach((entry) => {
        if (entry === current) return;
        entry.streamSession.status = 'done';
      });
      touchRuntimeEntries();
      scheduleHistoryRefresh();
      // 当前会话重连仍失败时，轮询确认入库后直接恢复结果，不要求用户来回切换。
      if (current && finished.includes(current)) {
        if (current.sessionId) await loadHistoryConversationIntoEntry(current);
        else reconnectRuntimeEntry(current);
      }
    } catch (error) {
      options.onError?.(error instanceof Error ? error : new Error(String(error)));
    } finally {
      runningStatusPolling = false;
    }
  }

  watch(runningHistoryIds, () => {
    if (!getDisconnectedRunningEntries().length) {
      window.clearInterval(runningStatusPollTimer);
      runningStatusPollTimer = undefined;
    } else if (!runningStatusPollTimer) {
      runningStatusPollTimer = window.setInterval(pollDisconnectedRunningEntries, 8000);
      pollDisconnectedRunningEntries();
    }
  });

  function createRuntime(entry: ConversationRuntimeEntry, initialMessages: AiChatMessage[] = []): AiChatRuntime {
    function rememberConversation(conversationId: string): void {
      entry.conversationId = conversationId;
      cacheRuntimeEntry(entry);
      upsertRuntimeHistoryItem(entry);
      if (entry.streamSession.pendingDisconnect) {
        entry.streamSession.pendingDisconnect = false;
        disconnectEntryStream(entry);
      }
    }

    function bindRun(sessionId: string, conversationId?: string): void {
      if (
        typeof sessionId !== 'string' ||
        !sessionId.trim() ||
        typeof conversationId !== 'string' ||
        !conversationId.trim() ||
        (entry.sessionId && entry.sessionId !== sessionId) ||
        (entry.conversationId && entry.conversationId !== conversationId)
      ) {
        throw new TypeError(useI18n().t('common.operationFailed'));
      }
      // 按 requestId 恢复时会先收到无序号的 run，回放可能再次包含同一运行的首帧。
      if (entry.sessionId === sessionId) return;
      entry.sessionId = sessionId;
      rememberConversation(conversationId);
    }

    return createAiChatRuntime({
      initialMessages,
      transport: createAgentChatTransport({
        onEvent(event) {
          const { streamSession } = entry;
          if (event.type === 'reset') {
            const { requestId, conversationId, runId } = event.reset ?? {};
            if (
              !requestId ||
              requestId !== streamSession.requestId ||
              !runId ||
              runtimeEntries.get(entry.key) !== entry
            ) {
              throw new TypeError(useI18n().t('common.operationFailed'));
            }
            // 重置帧无游标。先验证仍为本轮运行，随后只接受重发的关键帧和后续增量。
            bindRun(runId, conversationId);
            streamSession.lastSequence = 0;
            streamSession.pendingInteraction = undefined;
            return;
          }
          if (event.type === 'accepted') {
            const { requestId, conversationId } = event.accepted ?? {};
            if (
              !requestId ||
              requestId !== streamSession.requestId ||
              typeof conversationId !== 'string' ||
              !conversationId.trim() ||
              (entry.conversationId && entry.conversationId !== conversationId)
            ) {
              throw new TypeError(useI18n().t('common.operationFailed'));
            }
            if (runtimeEntries.get(entry.key) !== entry || streamSession.accepted || entry.sessionId) return;
            streamSession.accepted = true;
            rememberConversation(conversationId);
            return;
          }
          // 原始订阅断开后先核对原请求。连接错误不能替用户结束待确认的操作。
          if (isUnconfirmedStreamError(event)) {
            const lostStream =
              streamSession.status === 'streaming' && (entry.sessionId || streamSession.accepted || event.interrupted);
            if (lostStream || streamSession.pendingInteraction) return false;
          }
          // 临时正文只允许在当前已绑定的运行中显示，交互、取消和切换会话后忽略迟到快照。
          if (
            event.type === 'preview' &&
            (!entry.sessionId ||
              activeEntry.value !== entry ||
              streamSession.pendingInteraction ||
              !['streaming', 'reconnecting'].includes(streamSession.status))
          ) {
            return false;
          }
          // 等待回复时即使还有进度事件，也要能从追问前恢复。重复回放不能覆盖原断点。
          if (
            (event.type === 'preview' || event.type === 'chunk' || event.type === 'progress') &&
            event.sequence &&
            event.sequence <= streamSession.lastSequence
          ) {
            return false;
          }
          const dialogId = event.confirm?.dialogId;
          if (dialogId && streamSession.pendingInteraction?.dialogId !== dialogId) {
            // 用户可能在续接途中刚刚提交回复，跳过已处理的旧交互。
            if (event.sequence && event.sequence <= streamSession.lastSequence) return false;
            streamSession.pendingInteraction = { dialogId, before: streamSession.lastSequence };
          }
          updateEntrySequence(entry, event);

          if (event.type === 'done') {
            streamSession.pendingInteraction = undefined;
            streamSession.status = 'done';
            touchRuntimeEntries();
          } else if (event.type === 'error') {
            streamSession.pendingInteraction = undefined;
            streamSession.status = 'error';
            touchRuntimeEntries();
          }
        },
        send(context) {
          // 每一轮发送分配唯一 requestId，作为未产生 runId 前的取消锚点与保存兜底
          entry.sessionId = '';
          const requestId = createChatRequestId();
          entry.streamSession.requestId = requestId;
          entry.streamSession.accepted = false;
          entry.streamSession.lastSequence = 0;
          entry.streamSession.pendingInteraction = undefined;
          entry.streamSession.status = 'streaming';
          entry.streamSession.pendingDisconnect = false;
          entry.streamSession.reconnectVersion += 1;
          touchRuntimeEntries();

          return options.apis.streamAgentChat(
            {
              context: context.metadata?.mcps?.length ? undefined : context.metadata?.context,
              message: context.content,
              richAnswer: true,
              answerPreview: true,
              requestId,
              conversationId: entry.conversationId || undefined,
              modelId: context.metadata?.model?.id,
              mcpIds: context.metadata?.mcps?.map((mcp) => mcp.id),
              attachmentIds: getAttachmentIds(context.metadata?.attachments),
              picIds: getPicIds(context.metadata?.attachments),
            },
            {
              signal: context.signal,
              onSession(sessionId, conversationId) {
                if (context.signal?.aborted || entry.streamSession.requestId !== requestId) return;
                if (runtimeEntries.get(entry.key) === entry) bindRun(sessionId, conversationId);
              },
            }
          );
        },
        reconnect(context) {
          const { lastSequence, pendingInteraction, requestId } = entry.streamSession;

          // accepted 还没有运行号，继续按 requestId 从零续接，由服务端补齐 run 帧。
          const params = {
            conversationId: entry.sessionId ? entry.conversationId : undefined,
            requestId,
            lastSequence: entry.sessionId ? pendingInteraction?.before ?? lastSequence : 0,
            answerPreview: true,
          };
          const open = () =>
            options.apis.reconnectAgentChat(params, {
              signal: context.signal,
              onSession(sessionId, conversationId) {
                if (context.signal?.aborted || context.isActive?.() === false) return;
                bindRun(sessionId, conversationId);
              },
            });
          if (entry.sessionId) return open();
          const isCurrent = () =>
            !entry.sessionId && context.isActive?.() !== false && entry.streamSession.status === 'reconnecting';
          return lookupOriginalRun(open, isCurrent, context.signal);
        },
        getReconnectContext() {
          const { conversationId, sessionId } = entry;
          const { requestId, activeReconnectVersion: reconnectVersion, reconnectAbortController } = entry.streamSession;
          const signal = reconnectAbortController?.signal;
          const isActive = () =>
            !signal?.aborted &&
            Boolean(reconnectVersion && entry.streamSession.activeReconnectVersion === reconnectVersion) &&
            entry.streamSession.reconnectVersion === reconnectVersion &&
            entry.streamSession.requestId === requestId &&
            (!conversationId || entry.conversationId === conversationId) &&
            (!sessionId || entry.sessionId === sessionId) &&
            runtimeEntries.get(entry.key) === entry &&
            (!entry.conversationId || runtimeEntries.get(entry.conversationId) === entry) &&
            activeEntry.value === entry;
          const last = entry.runtime.state.messages.value.at(-1);
          const current = last?.role === 'assistant' && !last.metadata?.finishReason ? last : undefined;

          return {
            messageId: current?.id,
            startedAt: current?.metadata?.startedAt,
            signal,
            isActive,
            async handleReconnectFailure() {
              // 只有已绑定本轮 runId 才能核对历史。
              const isCurrent = () => isActive() && entry.streamSession.status === 'reconnecting';
              if (!entry.conversationId || !entry.sessionId || !requestId || !isCurrent()) return false;
              // 等待用户回复期间尚无本轮历史。保留卡片，回复成功后再从原断点续接。
              if (entry.streamSession.pendingInteraction) {
                entry.streamSession.status = 'disconnected';
                touchRuntimeEntries();
                return true;
              }
              let result = await loadHistoryConversationIntoEntry(entry, isCurrent);
              // 仅对已核对会话、尚缺本轮消息的情况限次等待。切换会话时立即中断。
              const delays = [400, 1600, 4000];
              for (let i = 0; result === 'pending' && i < delays.length && isCurrent(); i++) {
                // eslint-disable-next-line no-await-in-loop
                await waitForRecovery(delays[i], signal);
                if (!isCurrent()) return false;
                // eslint-disable-next-line no-await-in-loop
                result = await loadHistoryConversationIntoEntry(entry, isCurrent);
              }
              // 耗尽提交窗口后保留重连错误，避免空流或首包异常被 SDK 再次转入持续轮询。
              if (result === 'pending' && isCurrent()) {
                entry.streamSession.status = 'error';
                touchRuntimeEntries();
              }
              if (result === 'restored') scheduleHistoryRefresh();
              return result === 'restored';
            },
          };
        },
        async onReconnectFinished() {
          const { reconnectVersion } = entry.streamSession;
          try {
            await loadHistoryConversationIntoEntry(entry);
            scheduleHistoryRefresh();
          } finally {
            // 历史暂不可见或请求失败时，仍由状态轮询恢复本轮。
            if (
              entry.streamSession.reconnectVersion === reconnectVersion &&
              entry.streamSession.status === 'reconnecting'
            ) {
              entry.streamSession.status = 'disconnected';
              touchRuntimeEntries();
            }
          }
        },
      }),
      async onStop() {
        // 有 requestId 即可取消：未产生 runId / conversationId 时也能由后端按 requestId 定位、补停并保存部分块
        if (entry.streamSession.requestId) {
          entry.streamSession.status = 'cancelled';
          touchRuntimeEntries();
          await options.apis.cancelAgentChat({
            conversationId: entry.conversationId || undefined,
            sessionId: entry.sessionId || undefined,
            requestId: entry.streamSession.requestId,
          });
          return true;
        }
        return false;
      },
      onLocalStop() {
        abortEntryReconnect(entry);
      },
      onConfirmExpired(dialogId) {
        if (entry.streamSession.pendingInteraction?.dialogId === dialogId) {
          entry.streamSession.pendingInteraction = undefined;
        }
      },
      async onConfirm(data: AgentChatConfirmData, request) {
        if (entry.streamSession.pendingInteraction?.dialogId === data.dialogId && activeEntry.value === entry) {
          const { requestId } = entry.streamSession;
          await options.apis.confirmAgentChat(data.dialogId, request);
          if (requestId !== entry.streamSession.requestId) return;
          if (entry.streamSession.pendingInteraction?.dialogId === data.dialogId) {
            entry.streamSession.pendingInteraction = undefined;
          }
          // 普通追问在断流期间仍可回复，提交成功后继续订阅原任务。
          if (entry.streamSession.status === 'disconnected' && activeEntry.value === entry) {
            reconnectRuntimeEntry(entry);
          }
        }
      },
      async onFinish(event) {
        if (event?.isAbort && ['disconnected', 'reconnecting'].includes(entry.streamSession.status)) {
          touchRuntimeEntries();
          return;
        }

        const { conversationId, sessionId, streamSession } = entry;

        // SDK 在断流时也触发 onFinish。未收到终态时只自动续接一次，已有草稿由终态正文替换。
        // 点击停止后若未收到服务端终态，仍需核对实际结果，避免把本地断开误报为取消成功。
        if (['streaming', 'reconnecting', 'cancelled'].includes(streamSession.status)) {
          const latest = entry.runtime.state.messages.value.at(-1);
          const recover = streamSession.status === 'streaming' && !event?.isAbort && !latest?.metadata?.finishReason;
          streamSession.status = recover || (conversationId && sessionId) ? 'disconnected' : 'error';
          if (recover && !streamSession.pendingDisconnect && activeEntry.value === entry) {
            await reconnectRuntimeEntry(entry);
          } else {
            touchRuntimeEntries();
          }
          return;
        }

        if (!conversationId) {
          return;
        }

        // 生成结束后刷新历史，拿后端最终标题和排序，同时移除本地临时补位。
        scheduleHistoryRefresh();
      },
      onError: options.onError,
    });
  }

  function createConversation(initialMessages: AiChatMessage[] = []): AiChatRuntime {
    const entry = shallowReactive<ConversationRuntimeEntry>({
      // 新会话还没有后端 id，用前端临时 key 区分多次新建。
      key: `__new__${newConversationIndex}`,
      conversationId: '',
      sessionId: '',
      streamSession: createStreamSession('idle'),
      runtime: undefined as unknown as AiChatRuntime,
    });
    newConversationIndex += 1;
    entry.runtime = createRuntime(entry, initialMessages);
    cacheRuntimeEntry(entry);
    switchActiveEntry(entry);

    return entry.runtime;
  }

  async function loadMoreHistory(): Promise<void> {
    if (historyNoMore.value) {
      return;
    }

    await loadHistory();
  }

  async function searchHistory(keyword: string): Promise<void> {
    await loadHistory({ reset: true, keyword });
  }

  async function openHistoryConversation(conversationId: string): Promise<AiChatRuntime | undefined> {
    const cachedEntry = runtimeEntries.get(conversationId);

    if (cachedEntry) {
      switchActiveEntry(cachedEntry);

      if (resumeOnOpen(cachedEntry)) return cachedEntry.runtime;
      if (!isEntryRunning(cachedEntry) && cachedEntry.streamSession.status !== 'idle') {
        await loadHistoryConversationIntoEntry(cachedEntry);
      }

      return cachedEntry.runtime;
    }

    // 详情可能乱序返回。只有最后一次选择仍有效时才切换，加载失败也不打断当前会话。
    const pending = { conversationId };
    pendingHistoryOpen = pending;
    try {
      const detail = await options.apis.getAgentConversationDetail(conversationId);
      if (pendingHistoryOpen !== pending) return runtime.value;
      // 等待详情期间可能收到本轮 accepted，优先使用已绑定的本地消息、草稿和续接上下文。
      if (runtimeEntries.has(conversationId)) return openHistoryConversation(conversationId);
      const messages = (detail.messages ?? []).map(toAiChatMessage);

      const entry = shallowReactive<ConversationRuntimeEntry>({
        key: conversationId,
        conversationId,
        sessionId: '',
        streamSession: createStreamSession('done'),
        runtime: undefined as unknown as AiChatRuntime,
      });
      entry.runtime = createRuntime(entry, messages);
      cacheRuntimeEntry(entry);
      switchActiveEntry(entry);

      return entry.runtime;
    } catch (error) {
      if (pendingHistoryOpen !== pending) return runtime.value;
      pendingHistoryOpen = undefined;
      // eslint-disable-next-line no-console
      console.log(error);
      return runtime.value ?? createConversation();
    }
  }

  async function deleteHistoryConversation(conversationId: string): Promise<void> {
    try {
      await options.apis.deleteAgentConversation(conversationId);
      if (pendingHistoryOpen?.conversationId === conversationId) pendingHistoryOpen = undefined;
      historyItems.value = historyItems.value.filter((item) => item.id !== conversationId);
      const deletedEntry = runtimeEntries.get(conversationId);

      if (deletedEntry) {
        abortEntryReconnect(deletedEntry);
        deletedEntry.runtime.clear();
        Array.from(runtimeEntries.entries()).forEach(([key, entry]) => {
          if (entry === deletedEntry) {
            runtimeEntries.delete(key);
          }
        });
        touchRuntimeEntries();
      }

      if (activeHistoryId.value === conversationId) {
        createConversation();
      }
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function renameHistoryConversation(conversationId: string, title: string): Promise<void> {
    try {
      await options.apis.renameAgentConversation(conversationId, { title });
      historyItems.value = historyItems.value.map((item) => (item.id === conversationId ? { ...item, title } : item));
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  function clear(): void {
    pendingHistoryOpen = undefined;
    historyRequestVersion += 1;
    historyLoading.value = false;
    if (runningStatusPollTimer) {
      window.clearInterval(runningStatusPollTimer);
      runningStatusPollTimer = undefined;
    }

    if (historyRefreshTimer) {
      window.clearTimeout(historyRefreshTimer);
      historyRefreshTimer = undefined;
    }

    getUniqueRuntimeEntries().forEach((entry) => {
      abortEntryReconnect(entry);
      entry.runtime.clear();
    });
    runtimeEntries.clear();
    touchRuntimeEntries();
    activeEntry.value = undefined;
  }

  async function disconnectActiveConversation(): Promise<void> {
    pendingHistoryOpen = undefined;
    await disconnectEntryStream(activeEntry.value);
  }

  async function resumeActiveConversation(): Promise<void> {
    const entry = activeEntry.value;

    if (!entry) {
      return;
    }

    entry.streamSession.pendingDisconnect = false;
    if (resumeOnOpen(entry)) return;
    if (entry.streamSession.status === 'done' && entry.conversationId && entry.streamSession.requestId) {
      await loadHistoryConversationIntoEntry(entry);
    }
  }

  return {
    runtime,
    activeHistoryId,
    activeRuntimeKey,
    historyItems,
    historyLoading,
    historyLoadFailed,
    historyNoMore,
    runningHistoryIds,
    pendingConfirm,
    loading,
    createConversation,
    loadHistory,
    loadMoreHistory,
    searchHistory,
    openHistoryConversation,
    deleteHistoryConversation,
    renameHistoryConversation,
    disconnectActiveConversation,
    resumeActiveConversation,
    clear,
  };
}
