<template>
  <van-popup
    :show="true"
    teleport="body"
    transition-appear
    position="right"
    class="rich-editor"
    :style="viewportStyle"
    :close-on-click-overlay="false"
    :aria-label="label"
    @opened="editor?.commands.focus('end')"
  >
    <header>
      <button type="button" @click="cancel">{{ t('common.cancel') }}</button>
      <strong class="one-line-text">{{ label }}</strong>
      <button type="button" class="done" :disabled="!editor" @click="confirm">
        {{ t('formCreate.richText.done') }}
      </button>
    </header>
    <div ref="scrollArea" class="editor-body" @click.self="editor?.commands.focus('end')">
      <CrmRichText class="relative">
        <span v-if="showPlaceholder" class="pointer-events-none absolute w-full text-[var(--text-n6)]">
          {{ placeholder || t('formCreate.richText.editorPlaceholder') }}
        </span>
        <EditorContent v-if="editor" :editor="editor" />
      </CrmRichText>
    </div>
    <RichTextToolbar
      v-if="editor"
      v-model:panel="panel"
      :editor="editor"
      :can-upload="!!uploadParams"
      @image="selectImages"
      @collapse="collapse"
    />
    <!-- 微信、企业微信内使用通用图片类型唤起相册多选，具体格式由 insertImages 逐张校验。 -->
    <input ref="fileInput" type="file" accept="image/*" multiple hidden @change="onFiles" />
    <van-action-sheet
      :show="!!removeImage"
      teleport="body"
      :actions="[{ name: t('formCreate.richText.deleteImage'), color: 'var(--error-red)' }]"
      :cancel-text="t('common.cancel')"
      :close-on-popstate="false"
      @update:show="removeImage = undefined"
      @select="deleteImage"
    />
  </van-popup>
</template>

<script setup lang="ts">
  import { onBeforeRouteLeave } from 'vue-router';
  import { useEventListener, useResizeObserver } from '@vueuse/core';
  import { showConfirmDialog, showToast } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { useRichTextContent } from '@lib/shared/hooks/useRichTextContent';
  import { readRichText } from '@lib/shared/method/richText';
  import { richTextFieldLimits, type RichTextImageUploadParams } from '@lib/shared/models/richText';

  import { createImagePreviewCache, imagePreviewCacheKey } from '@/components/pure/crm-rich-text/imagePreviewCache';
  import CrmRichText from '@/components/pure/crm-rich-text/index.vue';
  import ImageNode from './imageNode.vue';
  import RichTextToolbar from './toolbar.vue';

  import { uploadRichTextImage } from '@/api/modules';

  import type { Node } from '@tiptap/pm/model';
  import { EditorContent, useEditor, VueNodeViewRenderer } from '@tiptap/vue-3';

  const props = defineProps<{
    value?: unknown;
    label: string;
    placeholder?: string;
    uploadParams?: RichTextImageUploadParams;
    approvalTaskId?: string;
  }>();
  const emit = defineEmits<{ (e: 'close'): void; (e: 'confirm', value: string): void }>();

  const { t } = useI18n();

  const panel = ref<'text' | 'paragraph'>();
  const scrollArea = ref<HTMLElement>();
  const fileInput = ref<HTMLInputElement>();
  const previews = createImagePreviewCache();
  provide(imagePreviewCacheKey, previews);
  onScopeDispose(previews.dispose);

  const {
    extensions,
    syncCounts,
    showPlaceholder,
    pendingCount,
    failedCount,
    serialize,
    insertImages,
    finishUploadedImages,
    handleImagePaste,
  } = useRichTextContent({
    imageView: VueNodeViewRenderer(ImageNode),
    approvalTaskId: () => props.approvalTaskId,
    newLineAfterImages: true,
    upload: async (file) => {
      if (!props.uploadParams) throw new Error('Missing rich text upload parameters');
      const taskId = props.approvalTaskId;
      const src = (await uploadRichTextImage(file, props.uploadParams)).data?.previewUrl?.trim();
      if (src) previews.remember(file, src, taskId);
      return src;
    },
    invalidImage: (reason) =>
      showToast(
        reason === 'type'
          ? t('formCreate.richText.invalidImage')
          : t('formCreate.advanced.overSize', { size: richTextFieldLimits.imageSizeMb })
      ),
  });

  // 每次打开使用独立文档，只有“完成”会将内容回填给表单。
  const editor = useEditor({
    content: readRichText(props.value),
    extensions,
    editorProps: {
      attributes: { 'aria-label': props.label, 'aria-multiline': 'true', 'role': 'textbox' },
      handlePaste: (_view, event, slice) => handleImagePaste(editor.value, event, slice),
    },
    onCreate: ({ editor: instance }) => syncCounts(instance),
    onFocus: () => {
      panel.value = undefined;
    },
    onUpdate: ({ editor: instance }) => {
      if (finishUploadedImages(instance)) return;
      syncCounts(instance);
    },
  });
  let original: Node | undefined;
  onMounted(() => {
    original = editor.value?.state.doc;
  });

  function collapse() {
    panel.value = undefined;
    editor.value?.view.dom.blur();
  }

  // 由编辑器统一管理菜单，删除时由节点获取最新位置。
  const removeImage = shallowRef<() => void>();
  provide('openRichTextImageMenu', (remove: () => void) => {
    collapse();
    removeImage.value = remove;
  });

  function deleteImage() {
    removeImage.value?.();
    removeImage.value = undefined;
  }

  function selectImages() {
    collapse();
    fileInput.value?.click();
  }

  function onFiles(event: Event) {
    const input = event.target as HTMLInputElement;
    if (editor.value) insertImages(editor.value, Array.from(input.files ?? []));
    input.value = '';
  }

  const confirming = ref(false);
  async function cancel() {
    if (confirming.value) return;
    if (original && !editor.value?.state.doc.eq(original)) {
      confirming.value = true;
      collapse();
      try {
        await showConfirmDialog({
          className: 'rich-editor-discard',
          title: t('formCreate.richText.discard'),
          message: t('formCreate.richText.discardTip'),
          cancelButtonText: t('formCreate.richText.continueEditing'),
          confirmButtonText: t('formCreate.richText.discardConfirm'),
          confirmButtonColor: 'var(--warning-yellow)',
        });
      } catch {
        return;
      } finally {
        confirming.value = false;
      }
    }
    emit('close');
  }
  // 系统返回键逐层收起弹层，最后再按编辑器的取消流程检查未保存的修改。
  onBeforeRouteLeave(() => {
    if (removeImage.value) removeImage.value = undefined;
    else cancel();
    return false;
  });

  function confirm() {
    const instance = editor.value;
    if (!instance) return;
    if (failedCount.value || pendingCount.value) {
      const failed = failedCount.value > 0;
      collapse();
      // 等格式面板收起、编辑区高度更新后再定位，优先显示需要用户处理的失败图片。
      nextTick(() => {
        const selector = failed ? '[data-upload-state="failed"]' : '[data-upload-state="uploading"]';
        scrollArea.value?.querySelector(selector)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
      });
      showToast({
        message: t(failed ? 'formCreate.richText.uploadFailed' : 'formCreate.richText.waitForUpload'),
        position: 'bottom',
      });
      return;
    }
    if (original && instance.state.doc.eq(original)) {
      emit('close');
      return;
    }
    const value = serialize(instance);
    if (new TextEncoder().encode(value).byteLength > richTextFieldLimits.contentSizeBytes) {
      showToast(t('formCreate.richText.contentTooLarge', { name: props.label }));
      return;
    }
    emit('confirm', value);
  }

  // iOS 键盘可能只改变可视视口并向上平移页面。
  const viewport = window.visualViewport;
  const viewportStyle = ref<Record<string, string>>({});
  function updateViewport() {
    if (viewport) viewportStyle.value = { height: `${viewport.height}px`, top: `${viewport.offsetTop}px` };
  }
  if (viewport) {
    updateViewport();
    useEventListener(viewport, 'resize', updateViewport);
    useEventListener(viewport, 'scroll', updateViewport);
  }
  useResizeObserver(scrollArea, () => {
    const instance = editor.value;
    // 收起键盘定位上传失败的图片时，避免视口变化又将页面滚回光标。
    if (!instance || instance.isDestroyed || !scrollArea.value || (!instance.isFocused && !panel.value)) return;
    const caret = instance.view.coordsAtPos(instance.state.selection.head);
    const area = scrollArea.value.getBoundingClientRect();
    if (caret.bottom > area.bottom - 12) scrollArea.value.scrollTop += caret.bottom - area.bottom + 12;
    else if (caret.top < area.top + 12) scrollArea.value.scrollTop += caret.top - area.top - 12;
  });
</script>

<style lang="less" scoped>
  :global(.rich-editor-discard .van-dialog__message) {
    text-align: center;
  }
  .rich-editor {
    top: 0;
    display: flex;
    padding-bottom: env(safe-area-inset-bottom);
    width: 100%;
    height: 100dvh;
    color: var(--text-n1);
    background: var(--text-n10);
    flex-direction: column;
    transform: none;
    header {
      display: grid;
      align-items: center;
      height: 48px;
      font-size: 16px;
      border-bottom: 1px solid var(--text-n8);
      text-align: center;
      flex: none;
      grid-template-columns: 80px minmax(0, 1fr) 80px;
      button {
        height: 100%;
        color: var(--text-n2);
        background: transparent;
        &.done {
          color: var(--primary-8);
        }
        &:disabled {
          color: var(--text-n6);
        }
      }
    }
  }
  .editor-body {
    overflow-y: auto;
    flex: 1;
    padding: 16px;
    min-height: 0;
    font-size: 16px;
    line-height: 1.6;
    overscroll-behavior: contain;
    :deep(.tiptap) {
      white-space: pre-wrap;
      outline: none;
      user-select: text;
    }
  }
</style>
