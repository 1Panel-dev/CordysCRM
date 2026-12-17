<template>
  <!-- 图片和操作按钮作为一个节点嵌入正文，光标不会进入节点内部。 -->
  <NodeViewWrapper
    as="span"
    class="my-[8px] inline-block max-w-full align-bottom"
    contenteditable="false"
    data-rich-text-image
    :data-rich-text-image-loading="node.attrs.src && !previewUrl && !previewFailed ? '' : undefined"
  >
    <!-- 图片框使用 inline-block，避免 Chrome 在行末 inline-flex 后首次拼音组词时提前提交。 -->
    <span
      v-if="previewUrl"
      ref="frame"
      class="crm-rich-text-image-frame relative inline-block max-w-full align-top"
      :class="{ 'crm-rich-text-image-selected': editor.isEditable && selected }"
      :style="{ width: displayWidth + 'px' }"
      @mousedown="preserveImageSelection"
      @click="selectImage"
    >
      <n-image
        ref="image"
        :src="previewUrl"
        :alt="t('crmFormCreate.richText.image')"
        :preview-disabled="editor.isEditable && !selected"
        class="crm-rich-text-thumbnail w-full"
        @load="onImageLoad"
      />
      <span
        v-if="editor.isEditable && selected"
        class="crm-rich-text-image-actions absolute end-[14px] top-[4px] z-[1] items-center gap-[2px] rounded-[var(--border-radius-small)] border border-[var(--text-n7)] bg-[var(--text-n10)] p-[2px]"
        role="group"
        :aria-label="t('crmFormCreate.richText.image')"
        @click.stop
      >
        <RichTextToolbarButton
          :icon="EyeOutline"
          :label="t('crmFormCreate.richText.previewImage')"
          @click="image?.showPreview()"
        />
        <RichTextToolbarButton :icon="TrashBinOutline" :label="t('common.delete')" @click="deleteNode" />
      </span>
      <template v-if="editor.isEditable && selected && defaultWidth">
        <button
          v-for="corner in corners"
          :key="corner.inset"
          :style="{ inset: corner.inset, cursor: corner.cursor }"
          type="button"
          class="crm-rich-text-resize"
          :aria-label="t('crmFormCreate.richText.resizeImage')"
          :title="t('crmFormCreate.richText.resizeImage')"
          @pointerdown.stop.prevent="startResize($event, corner)"
          @pointermove.stop="moveResize"
          @pointerup.stop="finishResize"
          @pointercancel="cancelResize"
          @lostpointercapture="cancelResize"
          @click.stop
          @keydown.left.stop.prevent="stepResize(-16)"
          @keydown.right.stop.prevent="stepResize(16)"
        ></button>
      </template>
    </span>
    <span
      v-else
      class="flex flex-wrap items-center gap-[8px] rounded-[var(--border-radius-small)] bg-[var(--text-n9)] px-[12px] py-[8px]"
    >
      <span role="status">
        {{ statusText }}
      </span>
      <n-button v-if="previewFailed" size="tiny" @click="previewAttempt++">
        {{ t('crmFormCreate.richText.retry') }}
      </n-button>
      <n-button
        v-if="!node.attrs.src && failed && editor.isEditable"
        size="tiny"
        @click="extension.options.retry(editor, node.attrs.uploadId)"
      >
        {{ t('crmFormCreate.richText.retry') }}
      </n-button>
      <n-button v-if="editor.isEditable" size="tiny" @click="deleteNode">
        {{ t('common.delete') }}
      </n-button>
    </span>
  </NodeViewWrapper>
</template>

<script setup lang="ts">
  import { type ImageInst, NButton, NImage } from 'naive-ui';
  import { EyeOutline, TrashBinOutline } from '@vicons/ionicons5';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import RichTextToolbarButton from './toolbarButton.vue';

  import { previewRichTextImage } from '@/api/modules';

  import { nodeViewProps, NodeViewWrapper } from '@tiptap/vue-3';

  // Tiptap 提供当前节点及删除节点等操作，上传状态由编辑器维护。
  const props = defineProps(nodeViewProps);
  const { t } = useI18n();
  const image = ref<ImageInst>();
  const previewUrl = ref<string>();
  const previewFailed = ref(false);
  const previewAttempt = ref(0);
  const failed = computed(() => props.extension.options.uploadStatus(props.node.attrs.uploadId) === 'failed');
  const statusText = computed(() => {
    if (props.node.attrs.src) {
      return t(
        previewFailed.value ? 'crmFormCreate.richText.imagePreviewFailed' : 'crmFormCreate.richText.imageLoading'
      );
    }
    return t(failed.value ? 'crmFormCreate.richText.imageFailed' : 'crmFormCreate.richText.imageUploading');
  });

  const frame = ref<HTMLElement>();
  const defaultWidth = ref(0);
  watch(
    [() => props.node.attrs.src, () => props.extension.options.approvalTaskId(), previewAttempt],
    async ([src, approvalTaskId], _previous, onCleanup) => {
      previewUrl.value = undefined;
      previewFailed.value = false;
      defaultWidth.value = 0;
      if (typeof src !== 'string' || !src) return;
      // 正文只能引用系统图片，认证请求始终发往固定的预览接口。
      const imageId = /^\/rich-text\/image\/preview\/([0-9]{1,32})$/.exec(src)?.[1];
      if (!imageId) {
        previewFailed.value = true;
        return;
      }

      const controller = new AbortController();
      let objectUrl: string | undefined;
      onCleanup(() => {
        controller.abort();
        if (objectUrl) URL.revokeObjectURL(objectUrl);
      });
      try {
        const blob = await previewRichTextImage(imageId, controller.signal, approvalTaskId);
        if (controller.signal.aborted) return;
        if (!blob.type.startsWith('image/')) {
          previewFailed.value = true;
          return;
        }
        objectUrl = URL.createObjectURL(blob);
        previewUrl.value = objectUrl;
      } catch {
        if (!controller.signal.aborted) previewFailed.value = true;
      }
    },
    { immediate: true }
  );
  const dragWidth = ref<number>();
  const displayWidth = computed(() => dragWidth.value ?? props.node.attrs.width ?? (defaultWidth.value || 360));
  const corners = [
    { inset: '0 auto auto 0', cursor: 'nwse-resize', dx: -1, dy: -1 },
    { inset: '0 0 auto auto', cursor: 'nesw-resize', dx: 1, dy: -1 },
    { inset: 'auto auto 0 0', cursor: 'nesw-resize', dx: -1, dy: 1 },
    { inset: 'auto 0 0 auto', cursor: 'nwse-resize', dx: 1, dy: 1 },
  ] as const;
  type Corner = (typeof corners)[number];
  let drag: { pointerId: number; x: number; y: number; width: number; slope: number; corner: Corner } | undefined;

  function onImageLoad(event: Event) {
    const { naturalWidth, naturalHeight } = event.target as HTMLImageElement;
    if (naturalHeight) defaultWidth.value = Math.min(naturalWidth, 360, (240 * naturalWidth) / naturalHeight);
  }

  function clampWidth(width: number) {
    const available = frame.value?.closest('p, h1, h2, h3, h4, h5, h6')?.clientWidth || width;
    return Math.max(1, Math.min(available, Math.max(32, Math.round(width))));
  }

  function startResize(event: PointerEvent, corner: Corner) {
    if (event.button !== 0 || drag || !frame.value) return;
    const { width, height } = frame.value.getBoundingClientRect();
    if (!width || !height) return;
    drag = { pointerId: event.pointerId, x: event.clientX, y: event.clientY, width, slope: height / width, corner };
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  }

  function moveResize(event: PointerEvent) {
    if (drag && drag.pointerId === event.pointerId) {
      const dx = (event.clientX - drag.x) * drag.corner.dx;
      const dy = (event.clientY - drag.y) * drag.corner.dy;
      // 将指针位移投影到图片对角线，横向、纵向和斜向拖动都保持原比例。
      dragWidth.value = clampWidth(drag.width + (dx + dy * drag.slope) / (1 + drag.slope ** 2));
    }
  }

  function cancelResize() {
    drag = undefined;
    dragWidth.value = undefined;
  }

  function finishResize(event: PointerEvent) {
    if (!drag || event.pointerId !== drag.pointerId) return;
    // 松手时一次写入文档，拖动过程不产生连续的撤销记录。
    if ((event.clientX !== drag.x || event.clientY !== drag.y) && props.editor.isEditable) {
      moveResize(event);
      props.updateAttributes({ width: dragWidth.value });
    }
    cancelResize();
  }

  function stepResize(delta: number) {
    if (frame.value) props.updateAttributes({ width: clampWidth(frame.value.getBoundingClientRect().width + delta) });
  }

  function preserveImageSelection(event: MouseEvent) {
    if (props.editor.isEditable && event.button === 0) event.preventDefault();
  }

  function selectImage() {
    if (!props.editor.isEditable || props.selected) return;
    const pos = props.getPos();
    if (typeof pos === 'number') props.editor.chain().focus().setNodeSelection(pos).run();
  }
</script>

<style scoped>
  [data-rich-text-image] + [data-rich-text-image],
  [data-rich-text-image] + .ProseMirror-separator + [data-rich-text-image] {
    margin-inline-start: 4px;
  }
  .crm-rich-text-image-frame {
    box-sizing: border-box;
    border: 1px solid transparent;
  }
  .crm-rich-text-image-selected {
    border-color: var(--primary-8);
  }
  .crm-rich-text-thumbnail :deep(img) {
    display: block;
    width: 100%;
    height: auto;
  }
  .crm-rich-text-resize {
    position: absolute;
    z-index: 2;
    width: 12px;
    height: 12px;
    border: 2px solid var(--text-n10);
    border-radius: 2px;
    background: var(--primary-8);
    touch-action: none;
  }
  .crm-rich-text-image-actions {
    display: none;
  }
  .ProseMirror-focused .crm-rich-text-image-actions,
  .crm-rich-text-image-actions:focus-within {
    display: flex;
  }
</style>
