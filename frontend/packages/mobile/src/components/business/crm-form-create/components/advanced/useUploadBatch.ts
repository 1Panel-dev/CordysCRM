import { showToast, type UploaderFileListItem } from 'vant';

import type { UploadBatch } from '@lib/shared/method/uploadValidation';

import type { Ref } from 'vue';

export default function useUploadBatch(
  fileList: Ref<UploaderFileListItem[]>,
  createBatch: (names: string[]) => UploadBatch
) {
  return (file: File | File[]) => {
    const batch = createBatch(fileList.value.map((item) => item.file?.name || ''));
    const valid = (Array.isArray(file) ? file : [file]).filter(batch.acceptFile);
    const warning = batch.getWarning();
    if (warning) showToast(warning);
    if (!valid.length) return false;
    // Vant 通过 Promise 接收过滤后的文件列表，直接返回数组仍会读取原始选择。
    return Array.isArray(file) ? Promise.resolve(valid) : true;
  };
}
