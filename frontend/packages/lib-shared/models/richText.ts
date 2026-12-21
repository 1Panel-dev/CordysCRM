export interface RichTextImageUploadParams {
  formId: string;
  fieldId: string;
  resourceId?: string;
  approvalTaskId?: string;
}

/** 富文本图片上传接口的返回值。 */
export interface RichTextImageUploadResult {
  imageId: string;
  previewUrl: string;
  expiresAt: number;
}

/** 同一段文字可叠加多个标记，例如同时加粗并附带链接。 */
export type RichTextMark =
  | { type: 'bold' | 'italic' | 'underline' | 'strike' }
  | { type: 'link'; attrs: { href: string } }
  | { type: 'highlight'; attrs: { color: string | null } }
  | { type: 'textStyle'; attrs: { color?: string | null; fontFamily?: string | null; fontSize?: string | null } };

type RichTextAlignment = 'left' | 'center' | 'right' | 'justify' | null;

/** 正文和标题共用的段落样式。indent 表示缩进级数，lineHeight 表示行高倍数。 */
type ParagraphAttrs = { textAlign?: RichTextAlignment; indent?: number; lineHeight?: string | null };

/** 文档节点通过 content 组织子节点，文本节点通过 marks 保存字符样式。 */
export type RichTextNode =
  | { type: 'paragraph'; attrs?: ParagraphAttrs; content?: RichTextNode[] }
  | { type: 'heading'; attrs: ParagraphAttrs & { level: number }; content?: RichTextNode[] }
  | { type: 'orderedList'; attrs?: { start?: number; type?: string | null }; content?: RichTextNode[] }
  | { type: 'bulletList' | 'listItem' | 'taskList'; content?: RichTextNode[] }
  | { type: 'taskItem'; attrs: { checked: boolean }; content?: RichTextNode[] }
  | { type: 'text'; text: string; marks?: RichTextMark[] }
  | { type: 'mention'; attrs: { id: string; label: string } }
  | { type: 'hardBreak' | 'horizontalRule' }
  // src 保存上传接口返回的 previewUrl，width 是用户设置的显示宽度（像素）。
  | { type: 'image'; attrs: { src: string; alt?: string; width?: number } };

/** 富文本字段的 JSON 存储格式。version 用于读取时识别格式，doc 保存编辑器文档。 */
export interface RichTextFieldValue {
  version: 1;
  doc: { type: 'doc'; content: RichTextNode[] };
}

export const richTextFieldLimits = {
  /** 单个富文本字段序列化后的 UTF-8 字节上限，对应 MySQL TEXT 容量。 */
  contentSizeBytes: 65_535,
  /** 单张图片的大小上限，按 1 MB = 1024 × 1024 字节校验。 */
  imageSizeMb: 20,
} as const;
