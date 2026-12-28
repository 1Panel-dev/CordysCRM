import { computed, ref, watch } from 'vue';

import { PreviewRichTextImageUrl } from '@lib/shared/api/requrls/system/module';

const imagePath = new RegExp(`^${PreviewRichTextImageUrl}/[0-9]{1,32}$`);

// 只允许正文引用系统图片。浏览器自动携带文件 Cookie，审批上下文只用于预览，不写回正文。
export default function useRichTextImagePreview(getSrc: () => unknown, getTaskId: () => string | undefined) {
  const previewUrl = computed(() => {
    const src = getSrc();
    if (typeof src !== 'string' || !imagePath.test(src)) return undefined;
    const taskId = getTaskId();
    return taskId ? `${src}?approvalTaskId=${encodeURIComponent(taskId)}` : src;
  });
  const previewState = ref<'loading' | 'loaded' | 'failed'>('loading');
  watch(previewUrl, () => {
    previewState.value = 'loading';
  });

  return { previewUrl, previewState };
}
