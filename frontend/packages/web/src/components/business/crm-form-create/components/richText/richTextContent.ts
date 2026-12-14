import type { JSONContent } from '@tiptap/core';

export default function writeRichText(doc: JSONContent): string {
  // 递归清理上传占位，仅保存已上传图片的预览路径和用户设置的显示宽度。
  function stripUploads(node: JSONContent): JSONContent | undefined {
    if (node.type === 'image') {
      const { src, width } = node.attrs ?? {};
      if (!src) return undefined;
      return { type: 'image', attrs: Number.isSafeInteger(width) && width > 0 ? { src, width } : { src } };
    }
    return node.content ? { ...node, content: node.content.flatMap((child) => stripUploads(child) ?? []) } : node;
  }

  return JSON.stringify({ version: 1, doc: stripUploads(doc) });
}
