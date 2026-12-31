<template>
  <van-cell-group inset class="h-full">
    <div class="crm-description flex h-full flex-col gap-[8px] overflow-auto px-[20px] py-[16px]">
      <div v-for="item of props.description" :key="item.label" class="crm-description-item">
        <slot :name="item.slotName" :item="item">
          <div v-if="item.isTitle" class="crm-description-title">{{ item.label }}</div>
          <div
            v-else-if="
              item.fieldInfo && [FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.fieldInfo.type)
            "
            class="flex w-full flex-wrap"
          >
            <div class="crm-description-label mb-[16px]">{{ item.label }}</div>
            <CrmSubTable
              v-if="item.fieldInfo?.subFields?.length"
              :data="item.value as Record<string,any>[]"
              :sub-fields="item.fieldInfo?.subFields || []"
              :option-map="item.optionMap"
              :sum-columns="item.fieldInfo?.sumColumns"
              :approval-task-id="approvalTaskId"
            />
            <div v-else>-</div>
          </div>
          <template v-else-if="item.fieldInfo && item.fieldInfo.type === FieldTypeEnum.STATISTIC">
            <div class="crm-description-label">{{ item.label }}</div>
            <div class="crm-description-value flex gap-[16px]">
              {{ item.value === null || item.value === undefined ? '-' : item.value }}
              <van-button
                size="mini"
                type="warning"
                plain
                class="!ml-[8px] !border-0 !text-[var(--warning-yellow)]"
                @click="handleReCalculation(item)"
              >
                <template #icon>
                  <CrmIcon name="iconicon_arithmetic" width="14px" height="14px" color="var(--warning-yellow)" />
                </template>
              </van-button>
            </div>
          </template>
          <template v-else>
            <div class="crm-description-label">{{ item.label }}</div>
            <div class="crm-description-value">
              <slot :name="item.valueSlotName" :item="item">
                <CrmRichText
                  v-if="item.fieldInfo?.type === FieldTypeEnum.RICH_TEXT"
                  :value="item.value"
                  :approval-task-id="approvalTaskId"
                />
                <template v-else-if="item.isImage">
                  <div v-if="(item.value as string[])?.length === 0">-</div>
                  <template v-else>
                    <van-image
                      v-for="img of item.value"
                      :key="img as string"
                      width="40"
                      height="40"
                      :src="`${PreviewPictureUrl}/${img}`"
                      @click="
                  () => {
                    showImagePreview({
                      images: (item.value as string[]).map((img) => `${PreviewPictureUrl}/${img}`),
                      closeable: true,
                      startPosition: (item.value as string[]).findIndex((image) => image === img),
                    });
                  }
                "
                    />
                  </template>
                </template>
                <CrmFileList
                  v-else-if="item.isAttachment && (item.value as any[])?.length"
                  embedded
                  :file-list="item.value as AttachmentInfo[]"
                  :readonly="props.readonly"
                  @delete-file="handleDeleteFile(item, $event)"
                />
                <!-- 文本和标签统一为右侧悬浮按钮留出空间，连续英文也能在列内换行。 -->
                <div v-else class="text-left [overflow-wrap:anywhere]">
                  <div
                    v-if="item.isLink && getFieldLink(item.value)"
                    class="text-[var(--primary-8)]"
                    @click="openLink(item)"
                  >
                    {{ item.value }}
                  </div>
                  <CrmTag v-else-if="Array.isArray(item.value) && item.value.length" :tag="item.value as any" />
                  <template v-else>{{ getDisplayValue(item.value as string) }}</template>
                </div>
              </slot>
            </div>
          </template>
        </slot>
      </div>
    </div>
  </van-cell-group>
</template>

<script setup lang="ts">
  import { showConfirmDialog, showImagePreview, showToast } from 'vant';

  import { PreviewPictureUrl } from '@lib/shared/api/requrls/system/module';
  import { FieldTypeEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { formatNumberValueToString, getFieldLink } from '@lib/shared/method/formCreate';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import CrmRichText from '@/components/pure/crm-rich-text/index.vue';
  import CrmSubTable from '@/components/pure/crm-sub-table/index.vue';
  import CrmTag from '@/components/pure/crm-tag/index.vue';
  import CrmFileList from '@/components/business/crm-file-list-pop/fileList.vue';

  import { refreshStatistic } from '@/api/modules';

  import type { AttachmentInfo, FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  export interface CrmDescriptionItem {
    label: string;
    value?: string | number | (string | number)[] | Record<string, any>[];
    isTag?: boolean;
    isImage?: boolean;
    isTitle?: boolean;
    slotName?: string;
    valueSlotName?: string;
    isAttachment?: boolean;
    fieldInfo?: FormCreateField;
    optionMap?: Record<string, any>;
    [key: string]: any;
  }

  const { t } = useI18n();

  const props = defineProps<{
    sourceId: string;
    description: CrmDescriptionItem[];
    approvalTaskId?: string;
    readonly?: boolean;
  }>();
  const emit = defineEmits<{
    (e: 'deleteFile', fieldId: string, fileId: string): void;
  }>();

  const getDisplayValue = (val?: string | number | (string | number)[]) => {
    if (typeof val === 'number') return val;
    if (typeof val === 'string' || Array.isArray(val)) return val.length > 0 ? val : '-';
    return '-';
  };

  function openLink(item: any) {
    const url = getFieldLink(item.value);
    if (!url) return;
    if (item.fieldInfo.openMode === 'openInCurrent') {
      window.location.href = url;
    } else {
      window.open(url, '_blank', 'noopener,noreferrer');
    }
  }

  function handleDeleteFile(item: CrmDescriptionItem, fileId: string) {
    if (item.fieldInfo?.id) {
      emit('deleteFile', item.fieldInfo.id, fileId);
    }
  }

  function handleReCalculation(item: CrmDescriptionItem) {
    showConfirmDialog({
      title: t('formCreate.advanced.reCalculation'),
      message: t('formCreate.advanced.reCalculationTip'),
      confirmButtonText: t('common.confirm'),
      confirmButtonColor: 'var(--warning-yellow)',
      beforeClose: async (action) => {
        if (action === 'confirm') {
          if (!item.fieldInfo) {
            return Promise.resolve(false);
          }
          try {
            const res = await refreshStatistic(props.sourceId, item.fieldInfo.id);
            item.value = formatNumberValueToString(res, item.fieldInfo);
            showToast({
              message: t('formCreate.advanced.reCalculationSuccess'),
              type: 'success',
            });
            return Promise.resolve(true);
          } catch (error) {
            // eslint-disable-next-line no-console
            console.log(error);
            return Promise.resolve(false);
          }
        } else {
          return Promise.resolve(true);
        }
      },
    });
  }
</script>

<style lang="less" scoped>
  .crm-description-item {
    @apply flex;

    gap: 16px;
    .crm-description-title {
      margin: 4px 0;
      font-size: 14px;
      font-weight: 600;
      color: var(--text-n1);
    }
    .crm-description-label {
      @apply shrink-0;

      word-break: break-all;
      width: 20%;
      font-size: 14px;
      color: var(--text-n2);
    }
    .crm-description-value {
      @apply min-w-0 flex-1;

      font-size: 14px;
      text-align: justify;
      color: var(--text-n1);
    }
  }
</style>
