<template>
  <button
    v-if="url"
    type="button"
    class="image-preview"
    :aria-label="t('formCreate.richText.previewImage')"
    @click="showImagePreview({ images: [url], closeable: true })"
  >
    <img
      :key="url"
      :src="url"
      :width="width && width > 0 ? width : undefined"
      :alt="alt || ''"
      @error="preview && cache.fail(preview)"
    />
  </button>
  <button v-else-if="preview?.failed" type="button" @click="cache.retry(src, approvalTaskId)">
    {{ t('formCreate.richText.retryPreview') }}
  </button>
  <van-loading v-else size="16" />
</template>

<script setup lang="ts">
  import { showImagePreview } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import { createImagePreviewCache, type ImagePreview, imagePreviewCacheKey } from './imagePreviewCache';

  const props = defineProps<{
    src: string;
    width?: number;
    alt?: string;
    approvalTaskId?: string;
  }>();
  const { t } = useI18n();
  const shared = inject(imagePreviewCacheKey, null);
  let cache: ReturnType<typeof createImagePreviewCache>;
  const preview = shallowRef<ImagePreview>();
  const url = computed(() => preview.value?.url);

  watch(
    [() => props.src, () => props.approvalTaskId],
    ([src, taskId], _previous, onCleanup) => {
      // 只读展示仍随单张图片释放资源，编辑中的预览由编辑器统一释放。
      cache = shared ?? createImagePreviewCache();
      if (!shared) onCleanup(cache.dispose);
      preview.value = cache.get(src, taskId);
    },
    { immediate: true }
  );
</script>
