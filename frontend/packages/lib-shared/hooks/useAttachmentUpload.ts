import { computed, reactive } from 'vue';

import { createUploadBatch, uploadSizeLimit } from '../method/uploadValidation';

interface AttachmentConfig {
  onlyOne?: boolean;
  limitSize?: string;
  accept?: string;
}

export default function useAttachmentUpload(getConfig: () => AttachmentConfig) {
  const maxCount = computed(() => (getConfig().onlyOne ? 1 : 10));
  const sizeLimit = computed(() => {
    const { limitSize } = getConfig();
    const size = parseInt(limitSize || '', 10) || 20;
    return uploadSizeLimit(size, limitSize?.includes('KB') ? 'KB' : 'MB');
  });
  const extensions = computed(() =>
    (getConfig().accept || '')
      .split(',')
      .map((value) => value.trim())
      .filter(Boolean)
      .map((value) => (value.startsWith('.') || value === '*/*' ? value : `.${value}`))
  );

  function createBatch(existingNames: string[]) {
    return createUploadBatch(
      { kind: 'attachment', extensions: extensions.value, sizeLimit: sizeLimit.value, maxCount: maxCount.value },
      existingNames
    );
  }

  return reactive({ maxCount, sizeLimit, createBatch });
}
