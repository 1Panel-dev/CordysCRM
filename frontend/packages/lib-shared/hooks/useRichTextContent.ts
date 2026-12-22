import { onBeforeUnmount, reactive, ref } from 'vue';

import { getGenerateId } from '@lib/shared/method';
import { richTextFieldLimits } from '@lib/shared/models/richText';
import {
  type ChainedCommands,
  type Editor,
  Extension,
  type JSONContent,
  Node,
  type NodeViewRenderer,
} from '@tiptap/core';
import Highlight from '@tiptap/extension-highlight';
import { TaskItem, TaskList } from '@tiptap/extension-list';
import TextAlign from '@tiptap/extension-text-align';
import { Color, FontFamily, FontSize, TextStyle } from '@tiptap/extension-text-style';
import type { Slice } from '@tiptap/pm/model';
import { Plugin, TextSelection } from '@tiptap/pm/state';
import { Decoration, DecorationSet } from '@tiptap/pm/view';
import StarterKit from '@tiptap/starter-kit';

function writeRichText(doc: JSONContent): string {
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

export function changeIndent(editor: Editor, chain: ChainedCommands, delta: number) {
  // 列表通过调整嵌套层级缩进，普通段落和标题则把缩进量保存在节点属性中。
  const item = editor.isActive('taskItem') ? 'taskItem' : 'listItem';
  if (editor.isActive(item)) {
    return delta > 0 ? chain.sinkListItem(item) : chain.liftListItem(item);
  }
  return chain.command(({ tr, state }) => {
    let changed = false;
    const { from, to } = state.selection;
    state.doc.nodesBetween(from, to, (node, pos) => {
      if (node.type.name === 'heading' || node.type.name === 'paragraph') {
        const indent = Math.max(0, Math.min(8, (Number(node.attrs.indent) || 0) + delta));
        if (indent === node.attrs.indent) return;
        changed = true;
        tr.setNodeMarkup(pos, undefined, { ...node.attrs, indent });
      }
    });
    // 工具栏也会通过 editor.can() 调用此命令，选区内所有段落都到达边界时禁用按钮。
    return changed;
  });
}

// 两端共用文档结构和上传状态，各自提供图片视图、上传接口与错误提示。
export function useRichTextContent(options: {
  imageView: NodeViewRenderer;
  upload: (file: File) => Promise<string | undefined>;
  approvalTaskId: () => string | undefined;
  invalidImage: (reason: 'type' | 'size') => void;
  imageTypes?: string[];
  newLineAfterImages?: boolean;
}) {
  const showPlaceholder = ref(false);
  const hasContent = ref(false);
  const hasTextOrImage = ref(false);
  const pendingCount = ref(0);
  const failedCount = ref(0);
  type ImageUpload = { status: 'uploading' | 'failed'; file: File } | { status: 'uploaded'; src: string };

  // uploadId 关联文档中的占位节点和内存中的上传状态，成功后将预览路径写入节点。
  const uploads = reactive(new Map<string, ImageUpload>());
  const imageTypes = options.imageTypes ?? ['image/jpeg', 'image/png', 'image/gif', 'image/bmp', 'image/webp'];

  function syncCounts(instance: Editor) {
    let pending = 0;
    let failed = 0;
    let hasBlocks = false;
    let hasUploadedImage = false;
    // 按当前文档统计，用户删除或撤销的占位不会继续阻止提交。
    const { doc } = instance.state;
    doc.descendants((node) => {
      if (node.type.name === 'horizontalRule') hasBlocks = true;
      if (node.type.name === 'image') {
        if (node.attrs.src) hasUploadedImage = true;
        else if (uploads.get(node.attrs.uploadId)?.status !== 'uploading') failed += 1;
        else pending += 1;
      }
    });
    const { firstChild, textContent } = doc;
    showPlaceholder.value =
      doc.childCount === 1 && firstChild?.type.name === 'paragraph' && firstChild.content.size === 0;
    pendingCount.value = pending;
    failedCount.value = failed;
    hasTextOrImage.value = !!textContent.trim() || hasUploadedImage;
    hasContent.value = hasTextOrImage.value || hasBlocks;
  }

  function serialize(instance: Editor) {
    // 空文档使用空字符串，让动态表单的必填规则能识别空段落和纯空白。
    return hasContent.value ? writeRichText(instance.getJSON()) : '';
  }

  function isValidImage(file: File) {
    if (!imageTypes.includes(file.type)) {
      options.invalidImage('type');
      return false;
    }
    const maxSize = richTextFieldLimits.imageSizeMb;
    if (file.size > maxSize * 1024 * 1024) {
      options.invalidImage('size');
      return false;
    }
    return true;
  }

  function finishUploadedImages(instance: Editor) {
    // 上传期间用户仍可编辑，按 uploadId 查找节点当前的位置。
    const transaction = instance.state.tr;
    transaction.doc.descendants((node, pos) => {
      if (node.type.name === 'image' && node.attrs.uploadId) {
        const upload = uploads.get(node.attrs.uploadId);
        if (upload?.status === 'uploaded') {
          transaction.setNodeMarkup(pos, undefined, { src: upload.src });
        }
      }
    });
    if (!transaction.docChanged) return false;
    // 补写预览路径是上传结果，不单独占用一次撤销操作。
    instance.view.dispatch(transaction.setMeta('addToHistory', false));
    return true;
  }

  async function uploadImage(instance: Editor, uploadId: string) {
    const upload = uploads.get(uploadId);
    if (upload?.status !== 'uploading') return;
    try {
      const previewUrl = await options.upload(upload.file);
      if (typeof previewUrl !== 'string' || !previewUrl.trim()) throw new Error('Missing rich text image preview URL');
      // 外部值变化或组件卸载时会清空上传状态，忽略随后返回的旧请求。
      if (uploads.get(uploadId) !== upload) return;
      // 用户可能已删除上传中的占位。保留上传结果，撤销删除时可按原 uploadId 补回图片。
      uploads.set(uploadId, { status: 'uploaded', src: previewUrl.trim() });
      if (!instance.isDestroyed) finishUploadedImages(instance);
    } catch {
      if (uploads.get(uploadId) !== upload) return;
      uploads.set(uploadId, { status: 'failed', file: upload.file });
      if (!instance.isDestroyed) syncCounts(instance);
    }
  }

  function retryImage(instance: Editor, uploadId: string) {
    const upload = uploads.get(uploadId);
    if (upload?.status === 'failed') {
      uploads.set(uploadId, { status: 'uploading', file: upload.file });
      syncCounts(instance);
      uploadImage(instance, uploadId);
    }
  }

  function insertImages(instance: Editor, selected: File[]) {
    if (!instance.isEditable) return;
    // 按选取顺序一次插入占位，图片展示顺序不受各请求完成先后的影响。
    const nodes = selected.filter(isValidImage).map((file) => {
      const uploadId = getGenerateId();
      uploads.set(uploadId, { status: 'uploading', file });
      return { type: 'image', attrs: { uploadId } };
    });
    if (!nodes.length) return;
    const chain = instance.chain().focus().insertContent(nodes);
    // 移动端将光标移到图片下方，插图和换行放在同一条命令链中，一次撤销即可还原。
    if (options.newLineAfterImages) chain.splitBlock();
    if (chain.run()) {
      nodes.forEach(({ attrs }) => {
        uploadImage(instance, attrs.uploadId);
      });
    } else {
      nodes.forEach(({ attrs }) => uploads.delete(attrs.uploadId));
    }
  }

  const imageExtension = Node.create({
    name: 'image',
    inline: true,
    group: 'inline',
    atom: true,
    addAttributes() {
      return {
        src: {
          default: null,
          parseHTML: (element) => element.getAttribute('data-rich-text-image-src') ?? element.getAttribute('src'),
          renderHTML: ({ src }) => (src ? { 'data-rich-text-image-src': src } : {}),
        },
        uploadId: { default: null, rendered: false, parseHTML: () => null },
        width: {
          default: null,
          parseHTML: (element) => {
            const width = Number(element.getAttribute('width'));
            return Number.isSafeInteger(width) && width > 0 ? width : null;
          },
        },
      };
    },
    addOptions() {
      return {
        retry: retryImage,
        getUpload: (id: string) => uploads.get(id),
        uploadStatus: (id: string) => uploads.get(id)?.status ?? 'failed',
        approvalTaskId: options.approvalTaskId,
      };
    },
    parseHTML() {
      return [{ tag: 'span[data-rich-text-image-src]' }, { tag: 'img[data-rich-text-image][src]' }];
    },
    renderHTML({ HTMLAttributes }) {
      // 剪贴板只携带图片地址和宽度，实际预览由节点视图带认证请求。
      return HTMLAttributes['data-rich-text-image-src'] ? ['span', HTMLAttributes] : ['span'];
    },
    addProseMirrorPlugins() {
      return [
        new Plugin({
          props: {
            decorations({ doc, selection }) {
              const cursor = selection instanceof TextSelection ? selection.$cursor : null;
              const image = cursor?.nodeBefore;
              if (!cursor || image?.type.name !== 'image' || cursor.nodeAfter?.isText) return null;
              // 行末的不可编辑图片会让浏览器按图片高度绘制光标，只替换此处的光标外观。
              return DecorationSet.create(doc, [
                Decoration.node(cursor.pos - image.nodeSize, cursor.pos, { class: 'crm-image-caret-after' }),
              ]);
            },
          },
        }),
      ];
    },
    addNodeView() {
      return options.imageView;
    },
  });

  const extensions = [
    StarterKit.configure({
      trailingNode: false,
      blockquote: false,
      code: false,
      codeBlock: false,
      link: { openOnClick: 'whenNotEditable', autolink: false, linkOnPaste: false },
    }),
    TextStyle,
    FontFamily,
    FontSize,
    Color,
    Highlight.configure({ multicolor: true }),
    TextAlign.configure({ types: ['heading', 'paragraph'] }),
    TaskList,
    TaskItem.configure({ nested: true }),
    Extension.create({
      name: 'preserveTypingMarks',
      dispatchTransaction({ transaction, next }) {
        const { selection, storedMarks } = this.editor.state;
        // 点击原光标位置也会重设选区，保留尚未输入的字体等格式。
        if (
          storedMarks &&
          transaction.getMeta('pointer') &&
          !transaction.docChanged &&
          !transaction.storedMarksSet &&
          transaction.selection.eq(selection)
        ) {
          transaction.setStoredMarks(storedMarks);
        }
        next(transaction);
      },
    }),
    Extension.create({
      name: 'paragraphLayout',
      addGlobalAttributes() {
        return [
          {
            types: ['paragraph', 'heading'],
            attributes: {
              indent: {
                default: 0,
                parseHTML: (element) => Number(element.dataset.indent) || 0,
                renderHTML: ({ indent }) =>
                  indent > 0
                    ? { 'data-indent': indent, 'style': `margin-inline-start: ${Math.min(indent, 8) * 2}em` }
                    : {},
              },
              lineHeight: {
                default: null,
                parseHTML: (element) =>
                  ['1', '1.5', '2'].includes(element.style.lineHeight) ? element.style.lineHeight : null,
                renderHTML: ({ lineHeight }) => (lineHeight ? { style: `line-height: ${lineHeight}` } : {}),
              },
            },
          },
        ];
      },
    }),
    imageExtension,
  ];

  function handleImagePaste(instance: Editor | undefined, event: ClipboardEvent, slice: Slice) {
    const images = Array.from(event.clipboardData?.files ?? []).filter((file) => file.type.startsWith('image/'));
    if (!instance?.isEditable || !images.length) return false;
    // 剪贴板同时带有图片文件和编辑器图文时，保留解析后的图文顺序。
    let hasCopiedImage = false;
    slice.content.descendants((node) => {
      if (node.type.name === 'image') hasCopiedImage = true;
    });
    if (hasCopiedImage) return false;
    insertImages(instance, images);
    return true;
  }

  const clearUploads = () => uploads.clear();
  onBeforeUnmount(clearUploads);
  return {
    extensions,
    showPlaceholder,
    hasContent,
    hasTextOrImage,
    pendingCount,
    failedCount,
    syncCounts,
    serialize,
    insertImages,
    finishUploadedImages,
    clearUploads,
    handleImagePaste,
    imageTypes,
  };
}
