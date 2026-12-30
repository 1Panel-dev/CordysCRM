import { computed, markRaw, ref, shallowRef, watch } from 'vue';

import { useI18n } from '../../hooks/useI18n';
import type { AiChatAttachment, AiChatMessage, AiChatMeta, AiChatSendOptions, AiChatSubmitPayload } from '../types';
import { getAiChatMessageText } from '../utils/message';
import type { AiChatRuntime, CreateAiChatRuntimeOptions } from './types';
import { Chat } from '@ai-sdk/vue';
import { AgentChatConfirmExpiredError } from '@lib/shared/api/modules/ai';
import type { AgentChatConfirmData, AgentChatConfirmRequest, AiPageContext, AiReference } from '@lib/shared/models/ai';
import type { ChatTransport, FileUIPart } from 'ai';

function createDefaultAiChatId(): string {
  return `ai_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

// 旧版交互不含这三个字段。带绑定信息的预览必须完整并在有效期内，不能降级为普通确认。
function isValidConfirmation(dialog: AgentChatConfirmData): boolean {
  const { writeId, previewVersion, expiresAt } = dialog;
  if (writeId === undefined && previewVersion === undefined && expiresAt === undefined) return true;
  return (
    dialog.confirmation === true &&
    typeof writeId === 'string' &&
    /^[0-9a-f]{32}$/.test(writeId) &&
    typeof previewVersion === 'number' &&
    Number.isSafeInteger(previewVersion) &&
    previewVersion > 0 &&
    typeof expiresAt === 'number' &&
    Number.isSafeInteger(expiresAt) &&
    expiresAt > Date.now()
  );
}

// AI SDK 的用户消息附件使用 file part；本地未上传成功、没有 URL 的附件只保留在 metadata 中展示。
function toFileParts(attachments: AiChatAttachment[] = []): FileUIPart[] {
  return attachments
    .filter((attachment) => Boolean(attachment.url))
    .map((attachment) => ({
      type: 'file',
      url: attachment.url as string,
      filename: attachment.name,
      mediaType: attachment.mimeType || 'application/octet-stream',
    }));
}

/**
 * 创建 AI Chat Runtime。
 * Runtime 是组件层访问 AI SDK Chat 的门面：UI 只操作 Runtime，不直接依赖 Chat 实例细节。
 */
export default function createAiChatRuntime(options: CreateAiChatRuntimeOptions = {}): AiChatRuntime {
  const createId = options.createId ?? createDefaultAiChatId;
  const input = ref(options.initialInput ?? '');
  const attachments = ref<AiChatAttachment[]>([...(options.initialAttachments ?? [])]);
  const selectedMcps = ref([...(options.initialSelectedMcps ?? [])]);
  const transport = shallowRef<ChatTransport<AiChatMessage> | undefined>(options.transport);
  const references = ref<AiReference[]>([]);
  const pageContext = ref<AiPageContext>();
  const omitPage = ref(false);
  const currentConfirm = ref<AgentChatConfirmData>();
  const answerPreview = ref('');
  const stopping = ref(false);
  let closedDialogId: string | undefined;
  const editingMessageId = ref('');
  const editingContent = ref('');
  let chatVersion = 0;

  function expireConfirmation(dialogId: string) {
    if (currentConfirm.value?.dialogId !== dialogId) return;
    currentConfirm.value = undefined;
    closedDialogId = dialogId;
    options.onConfirmExpired?.(dialogId);
  }

  watch(
    currentConfirm,
    (dialog, _, onCleanup) => {
      if (!dialog) return;
      if (!isValidConfirmation(dialog)) {
        expireConfirmation(dialog.dialogId);
        return;
      }
      if (dialog.expiresAt === undefined) return;
      const timer = window.setTimeout(() => expireConfirmation(dialog.dialogId), dialog.expiresAt - Date.now());
      onCleanup(() => window.clearTimeout(timer));
    },
    { flush: 'sync' }
  );

  function createChatInstance(messages: AiChatMessage[] = []): Chat<AiChatMessage> {
    // 重连可能已经替换了 Chat 实例，旧订阅的回调不能改变新流状态。
    chatVersion += 1;
    const version = chatVersion;
    const instance = new Chat<AiChatMessage>({
      id: options.id,
      messages,
      generateId: createId,
      transport: transport.value,
      onError(error) {
        if (version !== chatVersion) return;
        answerPreview.value = '';
        options.onError?.(error);
      },
      onData(dataPart) {
        if (version !== chatVersion) return;
        if (dataPart.type === 'data-preview') {
          if (!stopping.value && !currentConfirm.value && typeof dataPart.data === 'string') {
            answerPreview.value = dataPart.data;
          }
          return;
        }
        if (dataPart.type !== 'data-progress') answerPreview.value = '';
        if (dataPart.type === 'data-reset') {
          if (dataPart.data === 'all') currentConfirm.value = undefined;
          // Vue SDK 流式更新只浅拷贝外层消息。原地清理同一份 parts，后续帧仍追加到当前助手消息。
          const last = instance.messages.at(-1);
          if (last?.role === 'assistant' && !last.metadata?.finishReason) {
            const keep = dataPart.data === 'answer' ? last.parts.filter((part) => part.type === 'data-progress') : [];
            last.parts.splice(0, last.parts.length, ...keep);
          }
        } else if (dataPart.type === 'data-confirm') {
          const dialog = dataPart.data as AgentChatConfirmData;
          if (closedDialogId === dialog.dialogId) {
            options.onConfirmExpired?.(dialog.dialogId);
          } else if (currentConfirm.value?.dialogId !== dialog.dialogId) {
            currentConfirm.value = dialog;
          }
        } else if (dataPart.type === 'data-error') {
          currentConfirm.value = undefined;
        }
      },
      async onFinish(event) {
        if (version !== chatVersion) return;
        answerPreview.value = '';
        // 断线时仅保留普通追问已填内容。写入确认必须经原执行者核实后重新展示。
        if (event.message.metadata?.finishReason || event.isAbort || currentConfirm.value?.confirmation) {
          currentConfirm.value = undefined;
        }
        await options.onFinish?.(event);
      },
    });
    return instance;
  }

  // Chat 负责消息追加、流式合并、停止、重试和编辑后的重新请求。
  // Runtime 只补充 CRM 需要的输入草稿、附件和 MCP 状态。
  const chat = shallowRef(createChatInstance(options.initialMessages ?? []));

  const messages = computed(() => chat.value.messages);
  const status = computed(() => chat.value.status);
  const loading = computed(() => ['submitted', 'streaming'].includes(status.value));
  const streaming = computed(() => status.value === 'streaming');
  const error = computed(() => chat.value.error);
  const canSubmit = computed(() => !loading.value && (input.value.trim().length > 0 || attachments.value.length > 0));
  const canStop = computed(() => loading.value && !stopping.value);
  const pendingConfirm = computed(() => (stopping.value ? undefined : currentConfirm.value));
  const editingMessage = computed(() => chat.value.messages.find((message) => message.id === editingMessageId.value));
  const canSubmitEdit = computed(
    () => !loading.value && Boolean(editingMessageId.value) && editingContent.value.trim().length > 0
  );

  function setInput(value: string): void {
    input.value = value;
  }

  function setAttachments(value: AiChatAttachment[]): void {
    attachments.value = value;
  }

  function setSelectedMcps(value: typeof selectedMcps.value): void {
    selectedMcps.value = value;
  }

  function removeAttachment(attachmentId: string): void {
    attachments.value = attachments.value.filter((attachment) => attachment.id !== attachmentId);
  }

  function setEditingContent(value: string): void {
    editingContent.value = value;
  }

  function cancelEditMessage(): void {
    editingMessageId.value = '';
    editingContent.value = '';
  }

  function startEditMessage(messageId: string): void {
    if (loading.value) {
      return;
    }

    const targetMessage = chat.value.messages.find((message) => message.id === messageId);

    if (!targetMessage || targetMessage.role !== 'user') {
      return;
    }

    editingMessageId.value = messageId;
    editingContent.value = getAiChatMessageText(targetMessage, '\n').trim();
  }

  function appendMessage(message: AiChatMessage): void {
    chat.value.messages = [...chat.value.messages, message];
  }

  function updateMessage(messageId: string, patch: (message: AiChatMessage) => AiChatMessage): void {
    chat.value.messages = chat.value.messages.map((message) => (message.id === messageId ? patch(message) : message));
  }

  function getRetryMetadata(messageId?: string): AiChatMeta | undefined {
    const { messages: history } = chat.value;
    const targetIndex = messageId ? history.findIndex((message) => message.id === messageId) : history.length - 1;

    if (targetIndex < 0) {
      return undefined;
    }

    const targetMessage = history[targetIndex];

    if (targetMessage.role === 'user') {
      return targetMessage.metadata;
    }

    for (let index = targetIndex - 1; index >= 0; index -= 1) {
      const message = history[index];

      if (message.role === 'user') {
        return message.metadata;
      }
    }

    return undefined;
  }

  function reset(nextMessages: AiChatMessage[] = [], { keepDraft = false } = {}): void {
    answerPreview.value = '';
    chat.value.stop();
    chat.value.messages = nextMessages;
    chat.value.clearError();
    currentConfirm.value = undefined;
    cancelEditMessage();
    // 刷新历史只替换消息，保留该会话实时更新的草稿、引用和附件上传状态。
    if (keepDraft) return;
    input.value = '';
    attachments.value = [];
    selectedMcps.value = [];
    references.value = [];
  }

  function clear(): void {
    reset();
  }

  function getSubmitContext(sendOptions?: AiChatSendOptions) {
    if (sendOptions?.mcps?.length) return undefined;
    if (!omitPage.value) return sendOptions?.context;

    // 省略上下文时，模型可能继续沿用上轮的页面范围。显式说明页面已移除，只保留手动引用。
    return { filters: useI18n().t('aiContext.pageRemoved'), references: sendOptions?.context?.references };
  }

  async function submit(payload: AiChatSubmitPayload = {}): Promise<void> {
    const content = payload.content ?? input.value;
    const submitAttachments = payload.attachments ?? attachments.value;

    if (!content.trim() && submitAttachments.length === 0) {
      return;
    }

    const metadata: AiChatMeta = {
      ...payload.options,
      context: getSubmitContext(payload.options),
      attachments: submitAttachments,
    };

    // 发送后立即清空输入草稿，消息列表由 AI SDK Chat 自己追加 user message。
    input.value = '';
    attachments.value = [];
    selectedMcps.value = [];
    references.value = [];
    currentConfirm.value = undefined;

    await chat.value.sendMessage(
      {
        role: 'user',
        metadata,
        parts: [
          ...toFileParts(submitAttachments),
          ...(content.trim() ? [{ type: 'text' as const, text: content.trim() }] : []),
        ],
      },
      {
        metadata,
      }
    );
  }

  function markStopUnconfirmed(): void {
    const latestAssistantMessage = chat.value.messages.at(-1);

    // 当前轮可能尚未产生助手消息，或在取消请求返回前已结束。
    if (latestAssistantMessage?.role === 'user') {
      appendMessage({ id: createId(), role: 'assistant', parts: [], metadata: { finishReason: 'interrupted' } });
      return;
    }
    if (latestAssistantMessage?.role !== 'assistant' || latestAssistantMessage.metadata?.finishReason) {
      return;
    }

    updateMessage(latestAssistantMessage.id, (message) => ({
      ...message,
      metadata: {
        ...message.metadata,
        finishReason: 'interrupted',
      },
    }));
  }

  async function stop(): Promise<void> {
    if (!canStop.value) return;
    stopping.value = true;
    answerPreview.value = '';
    let active = true;
    // 取消响应可能晚于本轮结束。延迟的响应和定时器都不能停止用户随后发起的请求。
    function stopLocally(): void {
      if (!active) return;
      active = false;
      currentConfirm.value = undefined;
      chat.value.stop();
      options.onLocalStop?.();
      markStopUnconfirmed();
    }

    const timeout = window.setTimeout(stopLocally, 15000);
    const unwatch = watch(
      loading,
      (busy) => {
        if (busy) return;
        // 主动停止后流可能先于回执关闭，甚至尚未收到 run。已收到明确终态时保留服务端结果。
        if (active) {
          currentConfirm.value = undefined;
          markStopUnconfirmed();
        }
        active = false;
        stopping.value = false;
        window.clearTimeout(timeout);
        unwatch();
      },
      { flush: 'sync' }
    );

    try {
      // 等待服务端终态，保留停止前已提交操作的回执。
      if (!(await options.onStop?.())) stopLocally();
    } catch {
      stopLocally();
    }
  }

  async function disconnectStream(): Promise<void> {
    answerPreview.value = '';
    if (!loading.value) {
      return;
    }

    await chat.value.stop();
  }

  async function resumeStream(): Promise<void> {
    answerPreview.value = '';
    if (loading.value) {
      await chat.value.stop();
      const currentMessages = [...chat.value.messages];

      chat.value = createChatInstance(currentMessages);
    }

    await chat.value.resumeStream();
  }

  async function retry(messageId?: string, retryOptions: AiChatSendOptions = {}): Promise<void> {
    if (loading.value) {
      return;
    }

    const previous = getRetryMetadata(messageId);

    await chat.value.regenerate({
      messageId,
      // 历史消息没有保存模型元数据时，使用界面当前选择的模型；内存消息仍优先沿用原模型。
      metadata: {
        ...previous,
        model: previous?.model ?? retryOptions.model,
        context: getSubmitContext(previous),
      },
    });
  }

  async function edit(
    messageId: string,
    content: string,
    editOptions: AiChatSubmitPayload['options'] = {}
  ): Promise<void> {
    if (loading.value) {
      return;
    }

    const targetMessage = chat.value.messages.find((message) => message.id === messageId);

    if (!targetMessage || targetMessage.role !== 'user') {
      return;
    }

    const metadata: AiChatMeta = {
      ...targetMessage.metadata,
      model: editOptions.model ?? targetMessage.metadata?.model,
      mcps: editOptions.mcps ?? targetMessage.metadata?.mcps,
    };
    metadata.context = getSubmitContext(metadata);

    await chat.value.sendMessage(
      {
        messageId,
        role: 'user',
        metadata,
        parts: [
          ...toFileParts(metadata?.attachments),
          {
            type: 'text',
            text: content.trim(),
          },
        ],
      },
      {
        metadata,
      }
    );
  }

  async function submitEditMessage(editOptions?: AiChatSendOptions): Promise<void> {
    if (!canSubmitEdit.value) {
      return;
    }

    const messageId = editingMessageId.value;
    const content = editingContent.value.trim();

    cancelEditMessage();
    await edit(messageId, content, editOptions);
  }

  async function confirm(data: AgentChatConfirmData, request: AgentChatConfirmRequest): Promise<void> {
    const dialog = currentConfirm.value;
    if (stopping.value || !dialog || !data.dialogId || dialog.dialogId !== data.dialogId) return;
    const { dialogId, writeId, previewVersion } = dialog;
    if (!isValidConfirmation(dialog) || data.writeId !== writeId || data.previewVersion !== previewVersion) {
      expireConfirmation(dialogId);
      throw new AgentChatConfirmExpiredError(dialogId);
    }

    // 确认与取消均只使用当前服务端预览的绑定值，忽略界面传入的其他字段。
    try {
      await options.onConfirm?.(dialog, {
        outcome: request.outcome,
        answers: request.answers,
        ...(writeId && { writeId, previewVersion }),
      });
    } catch (confirmError) {
      if (!(confirmError instanceof AgentChatConfirmExpiredError)) throw confirmError;
      expireConfirmation(dialogId);
      if (request.outcome !== 'CANCELLED') throw confirmError;
    }
    if (currentConfirm.value?.dialogId === dialogId) {
      closedDialogId = dialogId;
      currentConfirm.value = undefined;
    }
  }

  const runtime: AiChatRuntime = {
    state: {
      messages,
      answerPreview,
      input,
      dismissedSuggestionId: ref<string>(),
      attachments,
      selectedMcps,
      references,
      pageContext,
      omitPage,
      status,
      loading,
      streaming,
      error,
      canSubmit,
      canStop,
      stopping,
      pendingConfirm,
      editingMessageId,
      editingContent,
      editingMessage,
      canSubmitEdit,
    },
    chat,
    transport,
    setInput,
    setAttachments,
    setSelectedMcps,
    removeAttachment,
    submit,
    disconnectStream,
    resumeStream,
    stop,
    retry,
    edit,
    startEditMessage,
    cancelEditMessage,
    setEditingContent,
    submitEditMessage,
    confirm,
    appendMessage,
    updateMessage,
    reset,
    clear,
  };

  return markRaw(runtime);
}
