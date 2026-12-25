import { type UploadSettledFileInfo, useMessage } from 'naive-ui';

import type { UploadBatch } from '@lib/shared/method/uploadValidation';

export default function useUploadBatch(createBatch: (existingNames: string[]) => UploadBatch) {
  const message = useMessage();
  const batches = new Map<UploadSettledFileInfo['batchId'], UploadBatch>();

  return ({ file, fileList }: { file: UploadSettledFileInfo; fileList: UploadSettledFileInfo[] }) => {
    if (!file.file) return false;
    const { batchId } = file;
    const batch = batches.get(batchId) ?? createBatch(fileList.map((item) => item.name));
    if (!batches.has(batchId)) {
      batches.set(batchId, batch);
      // NUpload 同步逐个调用同批文件的 beforeUpload，全部校验后再提示一次。
      queueMicrotask(() => {
        batches.delete(batchId);
        const warning = batch.getWarning();
        if (warning) message.warning(warning);
      });
    }
    return batch.acceptFile(file.file);
  };
}
