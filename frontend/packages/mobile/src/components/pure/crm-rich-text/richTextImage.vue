<template>
  <span v-if="!previewUrl">{{ alt || t('formCreate.richText.imagePreviewFailed') }}</span>
  <button v-else-if="previewState === 'failed'" type="button" @click="previewState = 'loading'">
    {{ t('formCreate.richText.retryPreview') }}
  </button>
  <button
    v-else
    v-show="previewState === 'loaded'"
    type="button"
    class="image-preview"
    :aria-label="t('formCreate.richText.previewImage')"
    @click="showImagePreview({ images: [previewUrl], closeable: true })"
  >
    <img
      :key="previewUrl"
      :src="previewUrl"
      :width="width && width > 0 ? width : undefined"
      :alt="alt || ''"
      @load="previewState = 'loaded'"
      @error="previewState = 'failed'"
    />
  </button>
  <van-loading v-if="previewUrl && previewState === 'loading'" size="16" />
</template>

<script setup lang="ts">
  import { showImagePreview } from 'vant';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import useRichTextImagePreview from '@lib/shared/hooks/useRichTextImagePreview';

  const props = defineProps<{
    src: string;
    width?: number;
    alt?: string;
    approvalTaskId?: string;
  }>();
  const { t } = useI18n();
  const { previewUrl, previewState } = useRichTextImagePreview(
    () => props.src,
    () => props.approvalTaskId
  );
</script>
