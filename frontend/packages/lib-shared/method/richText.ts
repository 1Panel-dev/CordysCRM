import type { RichTextFieldValue, RichTextNode } from '@lib/shared/models/richText';

// @成员后的空格可能被接口裁成空串。ProseMirror 会拒绝包含空文本节点的整篇文档，保留有效空格和空段落。
function removeEmptyTextNodes(nodes: RichTextNode[]): RichTextNode[] {
  return nodes.flatMap<RichTextNode>((node) => {
    if (node.type === 'text') return typeof node.text === 'string' && node.text.length > 0 ? node : [];
    if ('content' in node && Array.isArray(node.content)) {
      return { ...node, content: removeEmptyTextNodes(node.content) };
    }
    return node;
  });
}

export function readRichText(value: unknown): RichTextFieldValue['doc'] | undefined {
  try {
    const data = (typeof value === 'string' ? JSON.parse(value) : value) as RichTextFieldValue | undefined;
    if (data?.version === 1 && data.doc?.type === 'doc' && Array.isArray(data.doc.content)) {
      return { ...data.doc, content: removeEmptyTextNodes(data.doc.content) };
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
