<template>
  <NodeViewWrapper
    as="span"
    contenteditable="false"
    class="image-node inline-block max-w-full select-none align-bottom [&_img]:rounded-[var(--border-radius-small)]"
    :class="{ 'w-full': !node.attrs.src && !localUrl }"
    @pointerdown="startPress"
    @pointermove="movePress"
    @pointerup="stop"
    @pointercancel="stop"
    @pointerleave="stop"
    @contextmenu.prevent
    @click.capture="guardClick"
    @click.stop
  >
    <RichTextImage
      v-if="node.attrs.src"
      :src="node.attrs.src"
      :width="node.attrs.width"
      :approval-task-id="extension.options.approvalTaskId()"
    />
    <button
      v-else
      class="upload-frame"
      :class="{ 'has-preview': localUrl }"
      :data-upload-state="failed ? 'failed' : 'uploading'"
      :aria-disabled="!failed"
      type="button"
      @click="failed && extension.options.retry(editor, node.attrs.uploadId)"
    >
      <img v-if="localUrl" :src="localUrl" alt="" @error="onPreviewError" />
      <span class="upload-status" role="status">
        <van-icon v-if="failed" :name="localUrl ? 'replay' : 'photo-fail'" size="28" aria-hidden="true" />
        <van-loading v-else size="26" color="currentColor" />
        {{ t(failed ? 'formCreate.richText.retryUpload' : 'formCreate.richText.uploading') }}
      </span>
    </button>
  </NodeViewWrapper>
</template>

<script setup lang="ts">
  import { useTimeoutFn } from '@vueuse/core';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import { imagePreviewCacheKey } from '@/components/pure/crm-rich-text/imagePreviewCache';
  import RichTextImage from '@/components/pure/crm-rich-text/richTextImage.vue';

  import { nodeViewProps, NodeViewWrapper } from '@tiptap/vue-3';

  const props = defineProps(nodeViewProps);
  const { t } = useI18n();
  const previews = inject(imagePreviewCacheKey);
  const localPreview = computed(() => {
    const file = props.extension.options.getUpload(props.node.attrs.uploadId)?.file;
    return file ? previews?.local(file) : undefined;
  });
  const localUrl = computed(() => localPreview.value?.url);
  function onPreviewError() {
    if (localPreview.value) previews?.fail(localPreview.value);
  }

  const failed = computed(() => props.extension.options.uploadStatus(props.node.attrs.uploadId) === 'failed');
  const openMenu = inject<(remove: () => void) => void>('openRichTextImageMenu');
  let startX = 0;
  let startY = 0;
  let longPressed = false;
  const { start, stop, isPending } = useTimeoutFn(
    () => {
      longPressed = true;
      openMenu?.(props.deleteNode);
    },
    500,
    { immediate: false }
  );

  function startPress(event: PointerEvent) {
    longPressed = false;
    if (!event.isPrimary || event.button !== 0) {
      stop();
      return;
    }
    startX = event.clientX;
    startY = event.clientY;
    start();
  }

  function movePress(event: PointerEvent) {
    if (isPending.value && Math.hypot(event.clientX - startX, event.clientY - startY) > 10) stop();
  }

  // 长按松手后的合成 click 不能再触发图片预览或上传重试。
  function guardClick(event: MouseEvent) {
    if (!longPressed) return;
    longPressed = false;
    event.preventDefault();
    event.stopPropagation();
  }
</script>

<style scoped lang="less">
  .image-node {
    -webkit-touch-callout: none;
    :deep(img) {
      pointer-events: none;
    }
  }
  .upload-frame {
    display: grid;
    overflow: hidden;
    margin: 4px 0;
    width: 100%;
    min-height: 112px;
    border-radius: var(--border-radius-small);
    background: var(--text-n9);
    grid-template-columns: minmax(0, 1fr);
    place-items: center;
    img,
    .upload-status {
      grid-area: 1 / 1;
    }
    .upload-status {
      display: flex;
      justify-content: center;
      align-items: center;
      padding: 12px;
      font-size: 14px;
      font-weight: normal;
      line-height: 1.5;
      white-space: normal;
      color: var(--text-n2);
      flex-direction: column;
      gap: 8px;
      place-self: stretch;
    }
    &.has-preview .upload-status {
      position: relative;
      color: var(--text-n10);
      isolation: isolate;
      &::before {
        position: absolute;
        z-index: -1;
        background: var(--text-n0);
        opacity: 0.55;
        content: '';
        inset: 0;
      }
    }
  }
</style>
