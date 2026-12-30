import type { AiChatMessage, AiChatMeta } from '../types';
import parseAnswerSources from '../utils/answerSources';
import createProgressTracker from '../utils/progress';
import type { AgentChatStreamEvent } from '@lib/shared/models/ai';
import type { ChatTransport, UIMessageChunk } from 'ai';

type MarkdownDeltaKind = 'text' | 'reasoning';

const THINK_START_TAG = '<think>';
const THINK_END_TAG = '</think>';

interface MarkdownDeltaPiece {
  kind: MarkdownDeltaKind;
  content: string;
}

export interface AgentChatTransportOptions {
  /**
   * 业务侧真正的请求函数。
   * Transport 只关心它返回的 CRM agent 事件流，不关心接口地址、鉴权和会话字段如何拼装。
   */
  send: (context: {
    messages: AiChatMessage[];
    content: string;
    signal?: AbortSignal;
    metadata?: AiChatMeta;
  }) => AsyncIterable<AgentChatStreamEvent>;
  reconnect?: (context: { signal?: AbortSignal; isActive?: () => boolean }) => AsyncIterable<AgentChatStreamEvent>;
  getReconnectContext?: () => {
    messageId?: string;
    startedAt?: number;
    signal?: AbortSignal;
    isActive?: () => boolean;
    handleReconnectFailure?: () => Promise<boolean>;
  };
  onEvent?: (event: AgentChatStreamEvent) => void | false;
  onReconnectFinished?: () => void | Promise<void>;
}

// 创建被拒绝、派发前停止都可能没有 runId，但已是明确结果。
export function isUnconfirmedStreamError(event: AgentChatStreamEvent): boolean {
  return event.type === 'error' && !event.runId && !event.rejected && !event.stopped;
}

// 流式文本可能把 <think> 标签切成几段，这里先保留可疑尾巴，等下一段再判断。
function getPendingTagLength(content: string, tag: string): number {
  const maxLength = Math.min(content.length, tag.length - 1);

  for (let length = maxLength; length > 0; length -= 1) {
    if (tag.startsWith(content.slice(-length))) {
      return length;
    }
  }

  return 0;
}

function createThinkingMarkdownParser() {
  let buffer = '';
  let insideThinking = false;

  function getCurrentKind(): MarkdownDeltaKind {
    return insideThinking ? 'reasoning' : 'text';
  }

  // 后端当前把思考内容混在普通 chunk 中，用 <think>...</think> 包裹。
  // 这里拆成 AI SDK 原生的 text/reasoning 两类 part，UI 就不用再理解后端标签协议。
  function readAvailableContent(forceFlush = false): MarkdownDeltaPiece[] {
    const pieces: MarkdownDeltaPiece[] = [];

    function readNext(): void {
      if (!buffer) {
        return;
      }

      const targetTag = insideThinking ? THINK_END_TAG : THINK_START_TAG;
      const targetTagIndex = buffer.indexOf(targetTag);

      if (targetTagIndex >= 0) {
        pieces.push({
          kind: getCurrentKind(),
          content: buffer.slice(0, targetTagIndex),
        });
        buffer = buffer.slice(targetTagIndex + targetTag.length);
        insideThinking = !insideThinking;
        readNext();
        return;
      }

      const pendingTagLength = forceFlush ? 0 : getPendingTagLength(buffer, targetTag);
      const readableLength = buffer.length - pendingTagLength;

      if (readableLength <= 0) {
        return;
      }

      pieces.push({
        kind: getCurrentKind(),
        content: buffer.slice(0, readableLength),
      });
      buffer = buffer.slice(readableLength);
    }

    readNext();

    return pieces.filter((piece) => piece.content);
  }

  return {
    append(content: string) {
      buffer += content;
      return readAvailableContent();
    },
    flush() {
      return readAvailableContent(true);
    },
  };
}

function getLastUserText(messages: AiChatMessage[]): string {
  const lastUserMessage = [...messages].reverse().find((message) => message.role === 'user');

  return (
    lastUserMessage?.parts
      .filter((part) => part.type === 'text')
      .map((part) => part.text)
      .join('\n')
      .trim() ?? ''
  );
}

function getDuration(startTime?: number, endTime?: number): number | undefined {
  if (
    typeof startTime !== 'number' ||
    typeof endTime !== 'number' ||
    Number.isNaN(startTime) ||
    Number.isNaN(endTime) ||
    endTime < startTime
  ) {
    return undefined;
  }

  return endTime - startTime;
}

// AI SDK ChatTransport 需要返回 ReadableStream<UIMessageChunk>。
// 这里把 CRM 的 run/progress/chunk/confirm/error/done 事件转换成 AI SDK 可消费的 UI message stream。
function createReadableAgentUiStream(
  events: AsyncIterable<AgentChatStreamEvent>,
  options: Pick<AgentChatTransportOptions, 'onEvent'>,
  streamContext: {
    progress: ReturnType<typeof createProgressTracker>;
    messageId?: string;
    startedAt?: number;
    signal?: AbortSignal;
    isActive?: () => boolean;
    initial?: boolean;
  }
): ReadableStream<UIMessageChunk> {
  let parser = createThinkingMarkdownParser();

  return new ReadableStream<UIMessageChunk>({
    async start(controller) {
      let activePart: MarkdownDeltaKind | undefined;
      let activePartId = '';
      let partIndex = 0;
      let started = false;
      let finished = false;
      let runStartedAt = streamContext.startedAt;

      function isStreamActive(): boolean {
        return !streamContext.signal?.aborted && streamContext.isActive?.() !== false;
      }

      function enqueueStart(messageId?: string): void {
        if (started) {
          return;
        }

        const targetMessageId = messageId || streamContext.messageId;

        controller.enqueue({
          type: 'start',
          messageId: targetMessageId,
          messageMetadata: { startedAt: runStartedAt ?? Date.now() },
        });
        started = true;
      }

      // AI SDK 的 text/reasoning part 都需要 start/delta/end 三段式事件。
      function closeActivePart(): void {
        if (!activePart) {
          return;
        }

        controller.enqueue({
          type: activePart === 'reasoning' ? 'reasoning-end' : 'text-end',
          id: activePartId,
        });
        activePart = undefined;
        activePartId = '';
      }

      // 让 SDK 在已排队的旧分块之后处理清空指令，防止旧草稿在重置后再次写入。
      function discardDraft(scope: 'all' | 'answer'): void {
        closeActivePart();
        parser = createThinkingMarkdownParser();
        controller.enqueue({ type: 'data-reset', transient: true, data: scope });
      }

      function enqueuePiece(piece: MarkdownDeltaPiece): void {
        enqueueStart();

        if (activePart !== piece.kind) {
          closeActivePart();
          activePart = piece.kind;
          activePartId = `${piece.kind}_${partIndex}`;
          partIndex += 1;
          controller.enqueue({
            type: piece.kind === 'reasoning' ? 'reasoning-start' : 'text-start',
            id: activePartId,
          });
        }

        controller.enqueue({
          type: piece.kind === 'reasoning' ? 'reasoning-delta' : 'text-delta',
          id: activePartId,
          delta: piece.content,
        });
      }

      // finish 时一定 flush parser，避免流结束时残留半个标签或最后一段文本。
      function finish(messageMetadata?: AiChatMeta) {
        if (finished) {
          return;
        }

        parser.flush().forEach(enqueuePiece);
        closeActivePart();
        enqueueStart();
        controller.enqueue(messageMetadata ? { type: 'finish', messageMetadata } : { type: 'finish' });
        finished = true;
        controller.close();
      }

      async function consume(): Promise<void> {
        // CRM 把同一个终态拆为无序号的正文和紧随其后的 done。等到 done 确认格式，
        // 才能在新答复的草稿、代码里保留字面标签，旧流依然交给思考标签解析器。
        let finalChunk: string | undefined;
        let showingPreview = false;
        let hasDraft = Boolean(streamContext.messageId);
        // SSE 必须按序消费，提前结束时由异步迭代器释放底层连接。
        // eslint-disable-next-line no-restricted-syntax
        for await (const event of events) {
          if (!isStreamActive()) {
            controller.close();
            return;
          }

          const showEvent = options.onEvent?.(event) !== false;
          if (event.type === 'reset') {
            finalChunk = undefined;
            hasDraft = false;
            streamContext.progress.reset();
            discardDraft('all');
          }
          const richAnswer = event.type === 'done' && event.data?.state === 'SUCCESS' && event.data.richAnswer === true;
          // accepted 仅更新工作台的登记信息，重复回执也不能提前提交终态正文。
          if (event.type !== 'accepted' && event.type !== 'preview' && finalChunk !== undefined) {
            // CRM 的终态正文是一份完整回答。续接前已展示的增量草稿要整体替换。
            if (hasDraft && event.type === 'done' && event.data?.state === 'SUCCESS') discardDraft('answer');
            if (richAnswer) enqueuePiece({ kind: 'text', content: finalChunk });
            else parser.append(finalChunk).forEach(enqueuePiece);
            finalChunk = undefined;
          }

          if (event.type === 'run') {
            runStartedAt ??= Date.now();
            enqueueStart(event.run?.assistantMessageId);
          } else if (event.type === 'progress' && showEvent && event.progress) {
            const id = streamContext.progress.record(event.progress, event.sequence);
            if (id) {
              closeActivePart();
              enqueueStart();
              controller.enqueue({ type: 'data-progress', id, data: event.progress });
            }
          } else if (event.type === 'preview' && showEvent && finalChunk === undefined) {
            // 快照整体替换，既不交给思考标签解析器，也不写入可复用的消息 parts。
            enqueueStart();
            showingPreview = Boolean(event.content);
            controller.enqueue({ type: 'data-preview', transient: true, data: event.content ?? '' });
          } else if (event.type === 'chunk' && showEvent) {
            if (showingPreview) {
              controller.enqueue({ type: 'data-preview', transient: true, data: '' });
              showingPreview = false;
            }
            if (event.sequence === undefined) finalChunk = event.content;
            else {
              hasDraft = true;
              parser.append(event.content ?? '').forEach(enqueuePiece);
            }
          } else if (event.type === 'confirm' && showEvent) {
            closeActivePart();
            enqueueStart();
            controller.enqueue({
              type: 'data-confirm',
              // 已填字段只供当前交互核对，不写入会话消息。
              transient: true,
              id: event.confirm?.dialogId,
              data: event.confirm ?? {},
            });
            partIndex += 1;
          } else if (event.type === 'error' && showEvent) {
            closeActivePart();
            enqueueStart();
            controller.enqueue({
              type: 'data-error',
              id: `error_${partIndex}`,
              data: {
                message: event.errorMessage || '',
              },
            });
            const failure = !streamContext.initial && isUnconfirmedStreamError(event) ? 'interrupted' : 'failed';
            finish({
              finishReason: event.stopped ? 'stopped' : failure,
              retryUnsafe: failure === 'interrupted',
              duration: getDuration(runStartedAt, Date.now()),
            });
            return;
          } else if (event.type === 'done') {
            const duration = getDuration(runStartedAt, Date.now());

            finish({
              tokens: event.data?.totalTokens,
              runId: event.data?.runId,
              richAnswer,
              retryUnsafe: richAnswer && event.data?.retryUnsafe === true,
              sources: richAnswer ? parseAnswerSources(event.data?.sources) : undefined,
              duration,
              finishReason: 'completed',
            });
            return;
          }
        }

        if (!isStreamActive()) {
          controller.close();
          return;
        }

        // 未配对 done 的终态正文没有独立游标，断线后须随原终态一起重放。
        // run 前断开（含只收到 accepted）保留最后的用户消息，等待按 requestId 只读续接。
        if (!started && streamContext.initial) {
          controller.close();
          return;
        }
        finish(started || streamContext.messageId ? undefined : { finishReason: 'failed' });
      }

      try {
        await consume();
      } catch (error) {
        const disconnected = error instanceof TypeError || error instanceof SyntaxError;
        if (!started && streamContext.initial && isStreamActive() && disconnected) {
          // fetch 网络错误或截断的首帧可以只读续接，明确的 HTTP 拒绝仍按失败处理。
          controller.close();
        } else if (!started && !streamContext.messageId && isStreamActive()) {
          finish({ finishReason: 'failed' });
        } else {
          controller.error(error);
        }
      }
    },
  });
}

// 旧服务端拒绝按 requestId 恢复，或未找到原运行。结果未知时禁止一键重发。
function interruptedStream(): ReadableStream<UIMessageChunk> {
  return new ReadableStream({
    start(controller) {
      controller.enqueue({ type: 'finish', messageMetadata: { finishReason: 'interrupted', retryUnsafe: true } });
      controller.close();
    },
  });
}

async function readFirstEvent(events: AsyncIterable<AgentChatStreamEvent>): Promise<{
  run?: AgentChatStreamEvent;
  first?: AgentChatStreamEvent;
  rest: AsyncIterable<AgentChatStreamEvent>;
  close: () => Promise<void>;
}> {
  const iterator = events[Symbol.asyncIterator]();
  let run: AgentChatStreamEvent | undefined;
  let first: AgentChatStreamEvent | undefined;
  try {
    first = (await iterator.next()).value;
    // 首帧丢失时，服务端先用无序号的 run 补齐会话，再按原协议报告是否已归档。
    if (first?.type === 'run' && first.sequence === undefined) {
      run = first;
      first = (await iterator.next()).value;
    }
  } catch (error) {
    await iterator.return?.();
    throw error;
  }

  return {
    run,
    first,
    rest: { [Symbol.asyncIterator]: () => iterator },
    async close() {
      await iterator.return?.();
    },
  };
}

export default function createAgentChatTransport(options: AgentChatTransportOptions): ChatTransport<AiChatMessage> {
  // 每轮请求独立跟踪，只有续接原请求时才沿用未结束步骤的 ID。
  let progress = createProgressTracker();
  return {
    async sendMessages({ messages, abortSignal, metadata }) {
      progress = createProgressTracker();
      return createReadableAgentUiStream(
        options.send({
          messages,
          content: getLastUserText(messages),
          signal: abortSignal,
          metadata: metadata as AiChatMeta | undefined,
        }),
        options,
        { signal: abortSignal, initial: true, progress }
      );
    },
    async reconnectToStream() {
      if (!options.reconnect) {
        return null;
      }

      const reconnectContext = { ...options.getReconnectContext?.(), progress };
      const isActive = () => !reconnectContext.signal?.aborted && reconnectContext.isActive?.() !== false;
      if (!isActive()) return null;

      async function handleReconnectFailure(): Promise<boolean> {
        if (!isActive() || !reconnectContext.handleReconnectFailure) return false;
        try {
          return await reconnectContext.handleReconnectFailure();
        } catch {
          // 详情不可用时保留原始重连错误。
          return false;
        }
      }

      let stream: Awaited<ReturnType<typeof readFirstEvent>>;
      try {
        stream = await readFirstEvent(options.reconnect(reconnectContext));
      } catch (error) {
        if ((await handleReconnectFailure()) || !isActive()) return null;
        if (!reconnectContext.messageId) return interruptedStream();
        throw error;
      }

      // 空流或首条就是终态时不会再读取 rest。先释放 SSE，再按需核对已落库的回答。
      const { run, first, rest, close } = stream;
      const terminal = !first || first.type === 'error' || first.type === 'done' || first.reconnect?.finished;
      if (terminal || !isActive()) await close();
      if (!isActive()) return null;

      // 明确的运行终态、拒绝和停止不能被历史回填覆盖。
      if (!first || isUnconfirmedStreamError(first)) {
        if ((await handleReconnectFailure()) || !isActive()) return null;
        if (!first) return interruptedStream();
      }

      if (first.type === 'reconnect') {
        options.onEvent?.(first);
        if (first.reconnect?.finished) {
          await options.onReconnectFinished?.();
          return null;
        }

        if (!run) return createReadableAgentUiStream(rest, options, reconnectContext);
      }

      const firstEvent = first;

      async function* readFromFirst(): AsyncIterable<AgentChatStreamEvent> {
        let readingRest = false;
        try {
          if (run) yield run;
          if (firstEvent.type !== 'reconnect') yield firstEvent;
          readingRest = true;
          yield* rest;
        } finally {
          // 首条事件分发时若切换会话，尚未委托给 rest 的迭代器也需要关闭。
          if (!readingRest && !terminal) await close();
        }
      }

      return createReadableAgentUiStream(readFromFirst(), options, reconnectContext);
    },
  };
}
