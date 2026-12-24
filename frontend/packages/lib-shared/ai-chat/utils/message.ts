import type { AiChatMessage } from '../types';

export function canRetryAiChatMessage(message: AiChatMessage): boolean {
  const finish = message.metadata?.finishReason;
  if (message.role !== 'assistant' || !finish || finish === 'interrupted') return false;
  // 提交结果不明时不提供一键重发，避免创建重复记录。
  return !message.parts.some(
    (part) => part.type === 'data-progress' && ['PENDING', 'UNKNOWN'].includes(part.data.status)
  );
}

export function getAiChatMessageText(message: Pick<AiChatMessage, 'parts'>, separator = '\n\n'): string {
  return message.parts
    .filter((part) => part.type === 'text')
    .map((part) => part.text)
    .filter(Boolean)
    .join(separator);
}

export function getAiChatMessageCopyText(message: Pick<AiChatMessage, 'parts'>, separator = '\n\n'): string {
  return getAiChatMessageText(message, separator)
    .replace(/\[\[[^:\]]+:[^\]]+]]/g, '')
    .trim();
}
