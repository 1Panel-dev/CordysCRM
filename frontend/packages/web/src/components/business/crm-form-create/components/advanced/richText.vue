<template>
  <n-form-item
    ref="formItem"
    :label="fieldConfig.name"
    :label-placement="isSubTableField || isSubTableRender ? 'top' : formConfig?.labelPos"
    :show-label="!isSubTableRender && !isDefaultValueRender && !isDescriptionRender"
    :path="path"
    :rule="isDesignRender ? undefined : fieldRules"
    :required="required"
  >
    <template #label>
      <div v-if="fieldConfig.showLabel" class="flex h-[22px] items-center gap-[4px] whitespace-nowrap">
        <div class="one-line-text" :title="fieldConfig.name">{{ fieldConfig.name }}</div>
        <CrmIcon v-if="fieldConfig.resourceFieldId" type="iconicon_correlation" />
      </div>
      <div v-else class="h-[22px]"></div>
    </template>
    <div ref="fieldContent" class="w-full min-w-0" :inert="isDesignRender">
      <div v-if="fieldConfig.description" class="crm-form-create-item-desc" v-html="fieldConfig.description"></div>
      <RichText
        ref="richText"
        :collapsed="contentWidth < 100"
        :value="editorValue"
        :upload-params="uploadParams"
        :disabled="
          readonly || fieldConfig.editable === false || fieldConfig.readable === false || !!fieldConfig.resourceFieldId
        "
        :label="fieldConfig.name"
        :placeholder="fieldConfig.placeholder"
        @change="onChange"
      />
    </div>
  </n-form-item>
</template>

<script setup lang="ts">
  import { useElementSize } from '@vueuse/core';
  import { type FormItemInst, type FormItemRule, NFormItem } from 'naive-ui';

  import { FieldRuleEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { createRichTextFromPlainText } from '@lib/shared/method/richText';
  import type { RichTextImageUploadParams } from '@lib/shared/models/richText';
  import type { FormConfig } from '@lib/shared/models/system/module';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import RichText from '../richText/index.vue';

  import type { FormCreateField } from '../../types';

  const props = defineProps<{
    fieldConfig: FormCreateField;
    uploadParams?: RichTextImageUploadParams;
    formConfig?: FormConfig;
    isSubTableField?: boolean;
    isSubTableRender?: boolean;
    isDefaultValueRender?: boolean;
    isDescriptionRender?: boolean;
    path: string;
    readonly?: boolean;
    isDesignRender?: boolean;
  }>();
  const emit = defineEmits<{ (e: 'change', value: string): void }>();
  const value = defineModel<string>('value', { default: '' });
  const richText = ref<InstanceType<typeof RichText>>();
  const formItem = ref<FormItemInst>();
  const fieldContent = ref<HTMLElement>();
  // 空间不足以容纳插入、更多和全屏三个按钮时，改用全屏入口。
  const { width: contentWidth } = useElementSize(fieldContent);
  const { t } = useI18n();

  const editorValue = computed(() =>
    props.isDesignRender ? createRichTextFromPlainText(props.fieldConfig.defaultValue) : value.value
  );

  const required = computed(() => props.fieldConfig.rules.some((rule) => rule.key === FieldRuleEnum.REQUIRED));
  const fieldRules = computed<FormItemRule[]>(() => [
    ...props.fieldConfig.rules,
    {
      validator() {
        if (richText.value?.pendingCount) return new Error(t('crmFormCreate.advanced.waitForUpload'));
        if (richText.value?.failedCount) return new Error(t('crmFormCreate.advanced.uploadFailed'));
        if (required.value && value.value && richText.value?.hasTextOrImage === false) {
          return new Error(t('common.notNull', { value: props.fieldConfig.name }));
        }
        return true;
      },
    },
  ]);

  function onChange(nextValue: string) {
    value.value = nextValue;
    emit('change', nextValue);
    if (!props.isDesignRender) {
      nextTick(() => formItem.value?.validate('change').catch(() => undefined));
    }
  }
</script>
