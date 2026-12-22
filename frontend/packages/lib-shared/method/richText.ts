import type { RichTextFieldValue } from '@lib/shared/models/richText';

export function readRichText(value: unknown): RichTextFieldValue['doc'] | undefined {
  try {
    const data = (typeof value === 'string' ? JSON.parse(value) : value) as RichTextFieldValue | undefined;
    if (data?.version === 1 && data.doc?.type === 'doc' && Array.isArray(data.doc.content)) {
      return data.doc;
    }
  } catch {
    // 无法解析的字段值交给编辑器按空内容处理。
  }
  return undefined;
}

export function createRichTextFromPlainText(value: unknown): string {
  if (typeof value !== 'string' || !value.trim()) return '';

  // 字段配置中的默认值是多行纯文本，逐行转成段落以保留原有换行和空行。
  const doc: RichTextFieldValue['doc'] = {
    type: 'doc',
    content: value.split(/\r\n?|\n/).map((line) => ({
      type: 'paragraph',
      ...(line ? { content: [{ type: 'text', text: line }] } : {}),
    })),
  };
  return JSON.stringify({ version: 1, doc });
}
