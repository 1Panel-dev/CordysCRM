<template>
  <van-field
    :label="props.fieldConfig.showLabel ? props.fieldConfig.name : ''"
    :required="required"
    :rules="uploadRules"
    :disabled="!props.fieldConfig.editable || !!props.fieldConfig.resourceFieldId"
  >
    <template #input>
      <van-uploader
        v-model="fileList"
        :before-read="handleBeforeRead"
        :before-delete="handleBeforeDelete"
        :after-read="handleAfterRead"
        :accept="props.fieldConfig.accept || '*/*'"
        :max-count="attachment.maxCount"
        multiple
      >
        <div class="flex items-center gap-[8px]">
          <div class="flex h-[80px] w-[80px] items-center justify-center bg-[var(--text-n9)]">
            <CrmIconFont name="iconicon_add" />
          </div>
          <div class="flex-1 text-[12px] text-[var(--text-n4)]">
            {{
              `${t('formCreate.advanced.uploadFileTip', {
                type: props.fieldConfig.accept || t('formCreate.advanced.anyType'),
                size: attachment.sizeLimit.label,
              })}${t('formCreate.advanced.limitCount', { count: attachment.maxCount })}`
            }}
          </div>
        </div>
      </van-uploader>
    </template>
  </van-field>
</template>

<script setup lang="ts">
  import { FieldRule, UploaderFileListItem } from 'vant';

  import { PreviewAttachmentUrl } from '@lib/shared/api/requrls/system/module';
  import useAttachmentUpload from '@lib/shared/hooks/useAttachmentUpload';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIconFont from '@/components/pure/crm-icon-font/index.vue';

  import { uploadTempAttachment } from '@/api/modules';

  import useUploadBatch from './useUploadBatch';
  import { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  const props = defineProps<{
    fieldConfig: FormCreateField;
  }>();
  const emit = defineEmits<{
    (e: 'change', value: string[], files: UploaderFileListItem[]): void;
  }>();

  const { t } = useI18n();
  // 移动端仅通过文件选择器限制格式。
  const attachment = useAttachmentUpload(() => ({
    onlyOne: props.fieldConfig.onlyOne,
    limitSize: props.fieldConfig.limitSize,
  }));

  const fileKeys = defineModel<string[]>('value', {
    default: [],
  });
  const fileList = ref<UploaderFileListItem[]>([]);
  const required = computed(() => props.fieldConfig.rules.some((rule) => rule.key === 'required'));
  const uploadRules = computed<FieldRule[]>(() => [
    ...(props.fieldConfig.rules as FieldRule[]),
    {
      validator: () => {
        if (fileList.value.some((file) => file.status === 'uploading')) {
          return t('formCreate.advanced.waitForUpload');
        }
        return !fileList.value.some((file) => file.status === 'failed') || t('formCreate.advanced.uploadFailed');
      },
    },
  ]);

  const handleBeforeRead = useUploadBatch(fileList, attachment.createBatch);

  async function handleAfterRead(file: UploaderFileListItem | UploaderFileListItem[]) {
    if (Array.isArray(file)) {
      await Promise.all(
        file.map(async (item) => {
          if (!item.file) {
            return;
          }

          try {
            item.status = 'uploading';
            const res = await uploadTempAttachment(item.file);
            if (!fileList.value.some((current) => current.file === item.file)) return;
            fileKeys.value.push(...res.data);
            item.status = 'done';
            item.content = `${PreviewAttachmentUrl}/${res.data[0]}`;
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
            item.status = 'failed';
          }
        })
      );
      emit('change', fileKeys.value, fileList.value);
    } else {
      try {
        if (file.file) {
          file.status = 'uploading';
          const res = await uploadTempAttachment(file.file!);
          if (!fileList.value.some((item) => item.file === file.file)) return;
          fileKeys.value.push(...res.data);
          file.status = 'done';
          file.content = `${PreviewAttachmentUrl}/${res.data[0]}`;
          emit('change', fileKeys.value, fileList.value);
        }
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
        file.status = 'failed';
      }
    }
  }

  function handleBeforeDelete(file: UploaderFileListItem) {
    const index = fileList.value.findIndex(
      (item) => item === file || (file.file ? item.file === file.file : !!file.content && item.content === file.content)
    );
    if (index !== -1) {
      fileKeys.value = fileKeys.value.filter((key) => `${PreviewAttachmentUrl}/${key}` !== file.content);
      fileList.value.splice(index, 1);
    }
  }

  watch(
    () => props.fieldConfig.initialOptions,
    (arr) => {
      fileList.value =
        (arr?.map((e) => ({
          ...e,
          // Vant 的非图片附件名称取自 file.name；仅传 url 会把预览地址展示为文件名。
          file: e.file || new File([], e.name, { type: e.type }),
          status: 'done',
          url: `${PreviewAttachmentUrl}/${e.id}`,
          content: `${PreviewAttachmentUrl}/${e.id}`,
          isImage: /(jpg|jpeg|png|gif|bmp|webp|svg)$/i.test(e.type),
        })) as UploaderFileListItem[]) || [];
    },
    {
      immediate: true,
    }
  );
</script>

<style lang="less" scoped></style>
