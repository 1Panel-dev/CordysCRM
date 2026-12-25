import type {
  AgentChatProgressData,
  AgentConversationMessage,
  AiAnswerSource,
  AiBusinessContext,
} from '../../models/ai';
import type { AiChatAttachment, AiChatFinishReason, AiChatMessage, AiChatMessagePart } from '../types';
import parseAnswerSources from './answerSources';

type AiChatRole = AiChatMessage['role'];
type ParsedContentPiece =
  | {
      type: 'text';
      content: string;
    }
  | {
      type: 'json';
      content: Record<string, unknown>;
      raw: string;
    };

interface HistoryContentItem {
  type?: string;
  text?: string;
  answerLength?: number;
  retryUnsafe?: unknown;
  sources?: unknown;
  context?: AiBusinessContext;
  fileId?: string;
  name?: string;
  contentType?: string;
  size?: number;
}

interface ParsedMessageContent {
  text: string;
  answer?: string;
  retryUnsafe?: boolean;
  sources?: AiAnswerSource[];
  context?: AiBusinessContext;
  attachments: AiChatAttachment[];
}

const HISTORY_CONTENT_TYPES = new Set(['text', 'image', 'file', 'context']);

const THINK_START_TAG = '<think>';
const THINK_END_TAG = '</think>';

// 后端历史消息角色是大写枚举，前端 AI SDK UIMessage 使用小写角色。
function normalizeRole(role: AgentConversationMessage['role']): AiChatRole {
  return role === 'ASSISTANT' ? 'assistant' : 'user';
}

// 历史详情里的 assistant.content 会拼接多段 JSON。
// 其中有些只是 agent 运行统计/链路元信息，不应该作为消息内容渲染。
const AGENT_METADATA_KEYS = new Set([
  'agentName',
  'assistantMessageId',
  'averageLatencyMs',
  'callCount',
  'conversationId',
  'createdAt',
  'failureCount',
  'fallbackCount',
  'inputTokens',
  'lastUpdated',
  'modelBreakdown',
  'modelName',
  'orgId',
  'outputTokens',
  'requestId',
  'runId',
  'successCount',
  'successRate',
  'totalLatencyMs',
  'totalTokens',
  'userId',
  'userMessageId',
]);

function isProgressData(value: unknown): value is AgentChatProgressData {
  if (!value || typeof value !== 'object') {
    return false;
  }

  return (
    'actionId' in value &&
    'stage' in value &&
    'status' in value &&
    typeof value.actionId === 'string' &&
    typeof value.stage === 'string' &&
    typeof value.status === 'string'
  );
}

// 仅当一个 JSON 对象全部由元信息字段组成，并且包含关键链路字段时，才认为它是可丢弃的 agent metadata。
// 这样可以避免误删模型正常输出里的普通 JSON。
function isAgentMetadata(value: Record<string, unknown>): boolean {
  const keys = Object.keys(value);

  return (
    keys.length > 0 &&
    keys.every((key) => AGENT_METADATA_KEYS.has(key)) &&
    keys.some((key) => ['conversationId', 'requestId', 'runId', 'totalTokens'].includes(key))
  );
}

function isHistoryContentItem(value: unknown): value is HistoryContentItem {
  return (
    Boolean(value) && typeof value === 'object' && HISTORY_CONTENT_TYPES.has(String((value as HistoryContentItem).type))
  );
}

function toHistoryAttachment(item: HistoryContentItem): AiChatAttachment | undefined {
  if (!item.fileId || !['image', 'file'].includes(item.type ?? '')) {
    return undefined;
  }

  return {
    id: item.fileId,
    name: item.name || item.fileId,
    mimeType: item.contentType,
    size: item.size,
    kind: item.type === 'image' ? 'image' : 'file',
    status: 'done',
    metadata: {
      fileId: item.fileId,
    },
  };
}

function parseStructuredMessageContent(message: AgentConversationMessage): ParsedMessageContent | undefined {
  const { content, role, status } = message;
  if (!content) {
    return undefined;
  }

  try {
    const parsedContent = JSON.parse(content) as unknown;
    if (!Array.isArray(parsedContent)) return undefined;
    const items = parsedContent.filter(isHistoryContentItem);

    if (!items.some((item) => item.type !== 'context')) {
      return undefined;
    }

    // 只信任成功助手消息最外层的单个文本片段。Java 和 JS 都按 UTF-16 长度截取尾部正文。
    const [part] = items;
    if (
      role === 'ASSISTANT' &&
      status === 'done' &&
      parsedContent.length === 1 &&
      part.type === 'text' &&
      typeof part.text === 'string' &&
      typeof part.answerLength === 'number' &&
      Number.isSafeInteger(part.answerLength) &&
      part.answerLength > 0 &&
      part.answerLength <= part.text.length
    ) {
      return {
        text: part.text.slice(0, -part.answerLength),
        answer: part.text.slice(-part.answerLength),
        retryUnsafe: part.retryUnsafe === true,
        sources: parseAnswerSources(part.sources),
        attachments: [],
      };
    }

    return {
      text: items
        .filter((item) => item.type === 'text' && typeof item.text === 'string')
        .map((item) => item.text)
        .join('\n'),
      context: items.find((item) => item.type === 'context')?.context,
      attachments: items.map(toHistoryAttachment).filter((item): item is AiChatAttachment => Boolean(item)),
    };
  } catch {
    return undefined;
  }
}

// 从 content 的某个 "{" 开始读取一个完整 JSON 对象。
// 这里不用正则，是因为 JSON 字符串内部也可能包含花括号或转义引号，需要按括号深度解析。
function tryReadJsonObject(
  content: string,
  startIndex: number
): { value: Record<string, unknown>; raw: string; endIndex: number } | undefined {
  let depth = 0;
  let inString = false;
  let escaped = false;

  for (let index = startIndex; index < content.length; index += 1) {
    const char = content[index];

    if (inString) {
      if (escaped) {
        escaped = false;
      } else if (char === '\\') {
        escaped = true;
      } else if (char === '"') {
        inString = false;
      }
    } else if (char === '"') {
      inString = true;
    } else if (char === '{') {
      depth += 1;
    } else if (char === '}') {
      depth -= 1;

      if (depth === 0) {
        const jsonText = content.slice(startIndex, index + 1);

        try {
          const value = JSON.parse(jsonText) as unknown;

          if (value && typeof value === 'object' && !Array.isArray(value)) {
            return {
              value: value as Record<string, unknown>,
              raw: jsonText,
              endIndex: index + 1,
            };
          }
        } catch {
          return undefined;
        }
      }
    }
  }

  return undefined;
}

// 后端历史 content 形如：普通文本 + progress JSON + <think>...</think> + 正文 + metadata JSON。
// 代码块围栏：三反引号所在行。围栏内的内容整体按原文保留，
// 不参与 JSON/progress 解析，避免代码块内的 JSON/花括号被误切或误丢。
function collectCodeFenceRanges(content: string): Array<{ start: number; end: number }> {
  const fences = Array.from(content.matchAll(/^```[^\r\n]*$/gm));
  const ranges: Array<{ start: number; end: number }> = [];
  for (let i = 0; i < fences.length; i += 2) {
    const close = fences[i + 1];
    ranges.push({ start: fences[i].index, end: close ? close.index + close[0].length : content.length });
  }

  return ranges;
}

// 这里先按“嵌入 JSON 对象”切成 text/json 片段，后续再分别转换成 UIMessage part。
// 代码块围栏内的内容整体作为普通文本保留，不参与 JSON 解析。
function parseEmbeddedJsonContent(content: string): ParsedContentPiece[] {
  const fenceRanges = collectCodeFenceRanges(content);
  const pieces: ParsedContentPiece[] = [];
  let textStart = 0;
  let index = 0;

  let fenceIndex = 0;
  while (index < content.length) {
    const fence = fenceRanges[fenceIndex];
    const next = content.indexOf('{', index);
    if (next < 0) break;
    if (fence && next >= fence.start) {
      index = Math.max(index, fence.end);
      fenceIndex += 1;
    } else {
      const jsonObject = tryReadJsonObject(content, next);
      if (jsonObject) {
        if (textStart < next) pieces.push({ type: 'text', content: content.slice(textStart, next) });
        pieces.push({ type: 'json', content: jsonObject.value, raw: jsonObject.raw });
        index = jsonObject.endIndex;
        textStart = index;
      } else {
        index = next + 1;
      }
    }
  }

  if (textStart < content.length) {
    pieces.push({
      type: 'text',
      content: content.slice(textStart),
    });
  }

  return pieces;
}

// 将 <think>...</think> 里的内容转换成 reasoning part，其余文本转换成普通 text part。
// AI SDK 渲染层会根据 part.type 使用不同的思考/正文样式。
function appendThinkingTextParts(parts: AiChatMessagePart[], content: string): void {
  let rest = content;
  let insideThinking = false;

  while (rest) {
    const targetTag = insideThinking ? THINK_END_TAG : THINK_START_TAG;
    const tagIndex = rest.indexOf(targetTag);
    const text = tagIndex >= 0 ? rest.slice(0, tagIndex) : rest;

    if (text.trim()) {
      parts.push({
        type: insideThinking ? 'reasoning' : 'text',
        text,
      } as AiChatMessagePart);
    }

    if (tagIndex < 0) {
      break;
    }

    rest = rest.slice(tagIndex + targetTag.length);
    insideThinking = !insideThinking;
  }
}

function toAiChatMessageParts(
  role: AiChatRole,
  parsedContent: ParsedMessageContent,
  status?: AgentConversationMessage['status']
): AiChatMessagePart[] {
  if (role !== 'assistant') {
    return parsedContent.text ? [{ type: 'text', text: parsedContent.text }] : [];
  }

  // 与 AI SDK 按 id 原位更新一致。并行工具的完成顺序可能与发起顺序不同。
  const progress = new Map<string, AgentChatProgressData>();
  let body = '';
  parseEmbeddedJsonContent(parsedContent.text).forEach((piece, index) => {
    if (piece.type === 'text') {
      body += piece.content;
    } else if (isProgressData(piece.content)) {
      const id = piece.content.actionId || `progress_${index}`;
      const previous = progress.get(id);
      if (!previous || !(previous.sequence > piece.content.sequence)) {
        progress.set(id, piece.content);
      }
    } else if (!isAgentMetadata(piece.content)) {
      // 先拼回完整正文，避免普通 JSON 将 Markdown 或历史思考标签切成多段。
      body += piece.raw;
    }
  });

  const parts: AiChatMessagePart[] = [];
  progress.forEach((data, id) => parts.push({ type: 'data-progress', id, data }));
  if (parsedContent.answer !== undefined) {
    // 新版正文不再参与进度、元数据或思考标签解析，即使正文恰好是协议示例。
    parts.push({ type: 'text', text: parsedContent.answer });
  } else if (status === 'failed' || status === 'stopped') {
    // 终态异常由服务端以纯文本保存，不能按成功答复渲染或复制。
    const terminal: AiChatMessagePart[] = [];
    appendThinkingTextParts(terminal, body);
    const message = terminal
      .filter((part) => part.type === 'text')
      .map((part) => part.text)
      .join('')
      .trim();
    parts.push({ type: 'data-error', data: { message } });
  } else {
    appendThinkingTextParts(parts, body);
  }
  return parts;
}

function toFinishReason(status?: AgentConversationMessage['status']): AiChatFinishReason | undefined {
  if (status === 'done') {
    return 'completed';
  }

  return status;
}

export default function toAiChatMessage(message: AgentConversationMessage, index: number): AiChatMessage {
  const parsedContent: ParsedMessageContent = parseStructuredMessageContent(message) ?? {
    text: message.content || '',
    attachments: [],
  };
  const role = normalizeRole(message.role);
  const parts = toAiChatMessageParts(role, parsedContent, message.status);
  // 早期历史没有 status，仍保留已有答复；实时流缺少终态则需提示断开。
  const legacyAnswer = role === 'assistant' && parts.some((part) => part.type === 'text');

  return {
    id: message.id || `history_${index}`,
    role,
    metadata: {
      tokens: message.totalTokens || undefined,
      runId: message.runId,
      helpful: message.helpful ?? undefined,
      finishReason: toFinishReason(message.status) ?? (legacyAnswer ? 'completed' : undefined),
      context: role === 'user' ? parsedContent.context : undefined,
      sources: parsedContent.sources,
      richAnswer: parsedContent.answer !== undefined,
      retryUnsafe: parsedContent.retryUnsafe,
      attachments: parsedContent.attachments,
    },
    parts,
  };
}
