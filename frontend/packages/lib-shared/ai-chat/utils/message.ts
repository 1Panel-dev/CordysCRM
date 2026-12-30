import type { AiChatMessage } from '../types';
import splitAnswerParts from './answerParts';
import parseAnswerSources from './answerSources';

// 按钮只携带编号。类型与 ID 必须来自当前消息中已核验的引用，不能从正文拼接请求。
export function getClickedAnswerSource(message: AiChatMessage, event: MouseEvent) {
  if (message.role !== 'assistant' || message.metadata?.finishReason !== 'completed') return undefined;
  if (!(event.target instanceof Element)) return undefined;
  const button = event.target.closest<HTMLButtonElement>('.ai-answer button[data-ai-source]');
  const index = button?.dataset.aiSource;
  if (!index || !/^[1-9]\d*$/.test(index)) return undefined;
  return parseAnswerSources(message.metadata.sources)?.[Number(index) - 1];
}

export function canRetryAiChatMessage(message: AiChatMessage): boolean {
  const finish = message.metadata?.finishReason;
  if (message.role !== 'assistant' || !finish || finish === 'interrupted' || message.metadata?.retryUnsafe)
    return false;
  return !message.parts.some((part) => {
    // 兼容未携带 retryUnsafe 的失败/停止回执，避免按一键重试再次提交已发生的变更。
    if (part.type === 'data-error') return part.data.message?.includes('请不要重复提交');
    return part.type === 'data-progress' && ['PENDING', 'UNKNOWN', 'PARTIAL'].includes(part.data.status);
  });
}

export function getAiChatMessageText(message: Pick<AiChatMessage, 'parts'>, separator = '\n\n'): string {
  return message.parts
    .filter((part) => part.type === 'text')
    .map((part) => part.text)
    .filter(Boolean)
    .join(separator);
}

export function getAiChatMessageCopyText(
  message: Pick<AiChatMessage, 'role' | 'parts' | 'metadata'>,
  separator = '\n\n'
): string {
  const text = getAiChatMessageText(message, separator);
  const stripReferences = (value: string) => value.replace(/\[\[[^:\]]+:[^\]]+]]/g, '');
  if (message.role !== 'assistant' || !message.metadata?.richAnswer) return stripReferences(text).trim();
  const sources = message.metadata?.sources;
  return splitAnswerParts(text)
    .map((part) => {
      if (part.type === 'chart' && part.chart) {
        return [part.chart.title, ...part.chart.rows.map(({ name, value }) => `${name}: ${value}`)].join('\n');
      }
      if (part.type !== 'markdown') return part.text;
      const value = stripReferences(part.text);
      if (!sources?.length) return value;
      // 仅去掉正文中有对应记录的标记。代码示例、草稿和试算仍按原文复制。
      return value.replace(/```[\s\S]*?```|~~~[\s\S]*?~~~|`[^`\n]*`|〔([1-9]\d*)〕/g, (match, index) =>
        sources[Number(index) - 1] ? '' : match
      );
    })
    .join('\n')
    .trim();
}
