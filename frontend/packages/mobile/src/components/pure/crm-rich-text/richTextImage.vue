<template>
  <button
    v-if="url"
    type="button"
    class="image-preview"
    :aria-label="t('formCreate.richText.previewImage')"
    @click="showImagePreview({ images: [url], closeable: true })"
  >
    <img :src="url" :width="width && width > 0 ? width : undefined" :alt="alt || ''" />
  </button>
  <button v-else-if="failed" type="button" @click="attempt++">{{ t('formCreate.richText.retryPreview') }}</button>
  <van-loading v-else size="16" />
</template>

<script setup lang="ts">
  import { useObjectUrl } from '@vueuse/core';
  import { showImagePreview } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import { previewRichTextImage } from '@/api/modules';

  const props = defineProps<{ src: string; width?: number; alt?: string; approvalTaskId?: string }>();
  const { t } = useI18n();
  const blob = shallowRef<Blob>();
  const url = useObjectUrl(blob);
  const failed = ref(false);
  const attempt = ref(0);

  watch(
    [() => props.src, () => props.approvalTaskId, attempt],
    async ([src, approvalTaskId], _previous, onCleanup) => {
      blob.value = undefined;
      failed.value = false;
      const imageId = /^\/rich-text\/image\/preview\/([0-9]{1,32})$/.exec(src)?.[1];
      if (!imageId) {
        failed.value = true;
        return;
      }
      const controller = new AbortController();
      onCleanup(() => controller.abort());
      try {
        const image = await previewRichTextImage(imageId, controller.signal, approvalTaskId);
        if (controller.signal.aborted) return;
        if (image.type.startsWith('image/')) blob.value = image;
        else failed.value = true;
      } catch {
        if (!controller.signal.aborted) failed.value = true;
      }
    },
    { immediate: true }
  );
</script>
