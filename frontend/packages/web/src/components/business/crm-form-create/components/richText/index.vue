<template>
  <n-modal
    v-model:show="expanded"
    :auto-focus="false"
    @after-enter="editor?.commands.focus()"
    @after-leave="editor?.commands.focus()"
  >
    <div ref="fullscreenHost" class="crm-full-modal crm-rich-text-expanded" role="dialog" :aria-label="label" />
  </n-modal>
  <Teleport :to="fullscreenHost || 'body'" :disabled="!expanded || !fullscreenHost">
    <div
      class="w-full min-w-0"
      :class="{
        'rounded-[var(--border-radius-small)] border border-[var(--text-n7)]': !expanded && !readonly,
        'crm-rich-text-disabled': disabled,
      }"
    >
      <div v-if="editor && !readonly" :inert="disabled">
        <RichTextToolbar
          :key="String(disabled)"
          :editor="editor"
          :expanded="expanded"
          @toggle-expand="expanded = !expanded"
          @select-image="fileInput?.click()"
        />
      </div>
      <input
        ref="fileInput"
        type="file"
        :accept="imageTypes.join(',')"
        :disabled="!editable"
        multiple
        hidden
        @change="onFileSelect"
      />
      <div class="relative" :class="readonly ? '' : 'px-[12px] py-[8px]'">
        <div
          v-if="!readonly && showPlaceholder"
          class="pointer-events-none absolute"
          :style="{ color: disabled ? themeVars.placeholderColorDisabled : themeVars.placeholderColor }"
          aria-hidden="true"
        >
          {{ placeholder || t('crmFormCreate.richText.placeholder') }}
        </div>
        <n-image-group :render-toolbar="renderImageToolbar">
          <EditorContent
            v-if="editor && (!readonly || hasContent)"
            :editor="editor"
            :class="{ 'crm-rich-text-input': !readonly }"
          />
          <span v-else-if="readonly">-</span>
        </n-image-group>
      </div>
    </div>
  </Teleport>
</template>

<script setup lang="ts">
  import {
    type ImageGroupRenderToolbar,
    NImageGroup,
    NModal,
    uploadDownload,
    useMessage,
    useThemeVars,
  } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { getGenerateId } from '@lib/shared/method';
  import { readRichText } from '@lib/shared/method/richText';
  import { richTextFieldLimits, type RichTextImageUploadParams } from '@lib/shared/models/richText';

  import ImageNode from './imageNode.vue';
  import RichTextToolbar from './toolbar.vue';

  import { uploadRichTextImage } from '@/api/modules';

  import mentionExtension from './mention';
  import writeRichText from './richTextContent';
  import { type Editor, Extension, Node } from '@tiptap/core';
  import Highlight from '@tiptap/extension-highlight';
  import { TaskItem, TaskList } from '@tiptap/extension-list';
  import TextAlign from '@tiptap/extension-text-align';
  import { Color, FontFamily, FontSize, TextStyle } from '@tiptap/extension-text-style';
  import { history } from '@tiptap/pm/history';
  import { Plugin, TextSelection } from '@tiptap/pm/state';
  import { Decoration, DecorationSet } from '@tiptap/pm/view';
  import StarterKit from '@tiptap/starter-kit';
  import { EditorContent, useEditor, VueNodeViewRenderer } from '@tiptap/vue-3';

  const props = defineProps<{
    value?: unknown;
    uploadParams?: RichTextImageUploadParams;
    approvalTaskId?: string;
    readonly?: boolean;
    disabled?: boolean;
    label: string;
    placeholder?: string;
  }>();
  const emit = defineEmits<{ (e: 'change', value: string): void }>();

  const { t } = useI18n();
  const message = useMessage();
  const themeVars = useThemeVars();
  const editable = computed(() => !props.readonly && !props.disabled);

  const expanded = ref(false); // 是否是全屏
  const fullscreenHost = ref<HTMLElement>();
  const fileInput = ref<HTMLInputElement>();
  const showPlaceholder = ref(false);
  const hasContent = ref(false);
  const hasTextOrImage = ref(false);
  const pendingCount = ref(0);
  const failedCount = ref(0);
  type ImageUpload = { status: 'uploading' | 'failed'; file: File } | { status: 'uploaded'; src: string };

  // uploadId 关联文档中的占位节点和内存中的上传状态，成功后将预览路径写入节点。
  const uploads = reactive(new Map<string, ImageUpload>());
  const imageTypes = ['image/jpeg', 'image/png', 'image/gif', 'image/bmp', 'image/webp'];

  function downloadPreviewImage(event: MouseEvent) {
    event.stopPropagation();
    // 图片组切换后，使用预览层当前的 Blob 地址，复用已鉴权的图片内容。
    const toolbarButton = event.currentTarget as HTMLButtonElement;
    const src = toolbarButton.closest('.n-image-preview-container')?.querySelector('img')?.src;
    if (src?.startsWith('blob:')) uploadDownload(src, props.label || t('crmFormCreate.richText.image'));
  }

  const renderImageToolbar: ImageGroupRenderToolbar = ({ nodes }) => [
    nodes.prev,
    nodes.next,
    nodes.rotateCounterclockwise,
    nodes.rotateClockwise,
    nodes.resizeToOriginalSize,
    nodes.zoomOut,
    nodes.zoomIn,
    h('button', { 'type': 'button', 'aria-label': t('common.download'), 'onClickCapture': downloadPreviewImage }, [
      nodes.download,
    ]),
    nodes.close,
  ];

  function syncCounts(instance: Editor) {
    let pending = 0;
    let failed = 0;
    let hasBlocks = false;
    let hasInlineContent = false;
    // 按当前文档统计，用户删除或撤销的占位不会继续阻止提交。
    const { doc } = instance.state;
    doc.descendants((node) => {
      if (node.type.name === 'horizontalRule') hasBlocks = true;
      if (node.type.name === 'mention') hasInlineContent = true;
      if (node.type.name === 'image') {
        if (node.attrs.src) hasInlineContent = true;
        else if (uploads.get(node.attrs.uploadId)?.status !== 'uploading') failed += 1;
        else pending += 1;
      }
    });
    const { firstChild, textContent } = doc;
    showPlaceholder.value =
      doc.childCount === 1 && firstChild?.type.name === 'paragraph' && firstChild.content.size === 0;
    pendingCount.value = pending;
    failedCount.value = failed;
    hasTextOrImage.value = !!textContent.trim() || hasInlineContent;
    hasContent.value = hasTextOrImage.value || hasBlocks;
  }

  function serialize(instance: Editor) {
    // 空文档使用空字符串，让动态表单的必填规则能识别空段落和纯空白。
    return hasContent.value ? writeRichText(instance.getJSON()) : '';
  }

  function isValidImage(file: File) {
    if (!imageTypes.includes(file.type)) {
      message.warning(t('crmFormCreate.advanced.typeNotValid'));
      return false;
    }
    const maxSize = richTextFieldLimits.imageSizeMb;
    if (file.size > maxSize * 1024 * 1024) {
      message.warning(t('crmFormCreate.advanced.overSize', { size: `${maxSize}MB` }));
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
      if (!props.uploadParams) throw new Error('Missing rich text upload parameters');
      const { data } = await uploadRichTextImage(upload.file, props.uploadParams);
      const previewUrl = data?.previewUrl;
      if (typeof previewUrl !== 'string' || !previewUrl.trim()) throw new Error('Missing rich text image preview URL');
      // 外部值变化或组件卸载时会清空上传状态，忽略随后返回的旧请求。
      if (uploads.get(uploadId) !== upload) return;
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
    if (instance.chain().focus().insertContent(nodes).run()) {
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
        uploadStatus: (id: string) => uploads.get(id)?.status ?? 'failed',
        approvalTaskId: () => props.approvalTaskId ?? props.uploadParams?.approvalTaskId,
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
      return VueNodeViewRenderer(ImageNode);
    },
  });

  const editor = useEditor({
    content: readRichText(props.value),
    editable: editable.value,
    extensions: [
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
      mentionExtension,
    ],
    editorProps: {
      attributes: () => ({
        'class': 'crm-rich-text-content outline-none',
        'aria-label': props.label,
        'aria-multiline': 'true',
        'aria-readonly': String(!editable.value),
        'role': 'textbox',
      }),
      handlePaste(_view, event, slice) {
        const images = Array.from(event.clipboardData?.files ?? []).filter((file) => file.type.startsWith('image/'));
        if (!editable.value || !images.length) return false;
        // 剪贴板同时带有图片文件和编辑器图文时，保留解析后的图文顺序。
        let hasCopiedImage = false;
        slice.content.descendants((node) => {
          if (node.type.name === 'image') hasCopiedImage = true;
        });
        if (hasCopiedImage) return false;
        const instance = editor.value;
        if (!instance) return false;
        insertImages(instance, images);
        return true;
      },
    },
    onCreate: ({ editor: instance }) => syncCounts(instance),
    onUpdate: ({ editor: instance }) => {
      // 补写预览路径会触发下一次更新，由那次更新统一同步表单值。
      if (finishUploadedImages(instance)) return;
      syncCounts(instance);
      const value = serialize(instance);
      if (value !== (props.value || '')) emit('change', value);
    },
  });

  watch(
    () => props.value,
    (value) => {
      const instance = editor.value;
      // 表单回传刚收到的 change 值时，保留当前选区和上传中的占位。
      if (!instance || (value || '') === serialize(instance)) return;
      uploads.clear();
      // 外部载入的新值开启一段新的历史，例如保存并继续后的空白表单。
      instance.unregisterPlugin('history');
      instance.commands.setContent(readRichText(value) ?? '', { emitUpdate: false });
      instance.registerPlugin(history());
      syncCounts(instance);
    }
  );
  watch(editable, (canEdit) => {
    editor.value?.setEditable(canEdit, false);
    if (!canEdit) expanded.value = false;
  });
  onBeforeUnmount(() => uploads.clear());

  function onFileSelect(event: Event) {
    const input = event.target as HTMLInputElement;
    if (editor.value) insertImages(editor.value, Array.from(input.files ?? []));
    input.value = '';
  }

  // 动态表单在提交时读取上传状态和必填校验所需的内容状态。
  defineExpose({ pendingCount, failedCount, hasTextOrImage });
</script>

<style lang="less" scoped>
  .crm-rich-text-disabled {
    color: v-bind('themeVars.textColorDisabled');
    background-color: v-bind('themeVars.inputColorDisabled');
    :deep(.n-button) {
      color: inherit;
      background-color: transparent;
      opacity: 1;
    }
    :deep([inert] .n-button:disabled) {
      background-color: transparent !important;
    }
    :deep(.crm-rich-text-content) {
      -webkit-text-fill-color: v-bind('themeVars.textColorDisabled');
    }
  }
  .crm-rich-text-expanded {
    overflow: auto;
    margin: 0;
    width: 100%;
    height: 100dvh;
    background: var(--text-n10);
  }
  .crm-rich-text-input :deep(.crm-rich-text-content) {
    min-height: 96px;
  }
  :deep(.crm-rich-text-content) {
    overflow-wrap: anywhere;
    .crm-rich-text-mention {
      display: inline;
      margin: 0 2px;
      padding: 0 4px;
      border-radius: 4px;
      color: var(--text-n1);
      background: var(--text-n8);
      box-decoration-break: clone;
      word-break: break-all;
    }
    &[contenteditable='true']:focus:has(.crm-image-caret-after) {
      caret-color: transparent;
      .crm-image-caret-after {
        position: relative;
        &::after {
          position: absolute;
          inset-inline-end: -1px;
          bottom: 0;
          width: 1px;
          height: 1em;
          background-color: currentcolor;
          pointer-events: none;
          content: '';
          animation: crm-image-caret-blink 1s step-end infinite;
          @media (prefers-reduced-motion: reduce) {
            animation: none;
          }
        }
      }
    }
    h1,
    h2,
    h3,
    h4,
    h5,
    h6 {
      margin-block: 0.5em 0.25em;
      font-weight: 600;
      line-height: 1.35;
    }
    h1 {
      font-size: 1.75em;
    }
    h2 {
      font-size: 1.5em;
    }
    h3 {
      font-size: 1.25em;
    }
    h4 {
      font-size: 1.125em;
    }
    h5 {
      font-size: 1em;
    }
    h6 {
      font-size: 0.875em;
    }
    ul {
      padding-inline-start: 1.5em;
      list-style-type: disc;
    }
    ol {
      padding-inline-start: 1.5em;
      list-style-type: decimal;
      ol > li::marker {
        content: counters(list-item, '.') '. ';
      }
    }
    ul[data-type='taskList'] {
      padding-inline-start: 0;
      list-style: none;
      > li {
        display: flex;
        align-items: baseline;
        gap: 8px;
        > label {
          flex: none;
        }
        > div {
          flex: 1;
          min-width: 0;
        }
      }
      ul[data-type='taskList'] {
        padding-inline-start: 1em;
      }
    }
    hr {
      margin-block: 12px;
      border-top: 1px solid var(--text-n7);
    }
    a {
      text-decoration: underline;
      color: var(--primary-8);
    }
  }
  @keyframes crm-image-caret-blink {
    50% {
      opacity: 0;
    }
  }
</style>
