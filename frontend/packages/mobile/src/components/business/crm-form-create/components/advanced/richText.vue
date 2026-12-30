<template>
  <van-field
    readonly
    label-align="left"
    :is-link="editable"
    :label="fieldConfig.showLabel ? fieldConfig.name : ''"
    :name="fieldConfig.id"
    :model-value="fieldValue"
    :rules="required ? [{ required: true, message: requiredMessage }] : []"
    @click="open"
    @keydown.enter.self.prevent="open"
    @keydown.space.self.prevent="open"
  >
    <template #input>
      <span v-if="editable && !hasContent" class="text-[var(--text-n4)]">{{
        fieldConfig.placeholder || t('formCreate.richText.placeholder')
      }}</span>
      <CrmRichText v-else :value="value" :approval-task-id="approvalTaskId" />
    </template>
  </van-field>
  <RichTextEditor
    v-if="editing && editable"
    :value="value"
    :label="fieldConfig.name"
    :placeholder="fieldConfig.placeholder"
    :upload-params="uploadParams"
    :approval-task-id="approvalTaskId"
    @close="editing = false"
    @confirm="confirm"
  />
</template>

<script setup lang="ts">
  import { defineAsyncComponent } from 'vue';

  import { FieldRuleEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { readRichText } from '@lib/shared/method/richText';
  import type { RichTextImageUploadParams, RichTextNode } from '@lib/shared/models/richText';

  import CrmRichText from '@/components/pure/crm-rich-text/index.vue';

  import type { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  const RichTextEditor = defineAsyncComponent(() => import('../richText/richTextEditor.vue'));
  const props = defineProps<{
    fieldConfig: FormCreateField;
    approvalTaskId?: string;
    uploadParams?: RichTextImageUploadParams;
  }>();
  const emit = defineEmits<{ (e: 'change', value: string): void }>();

  const value = defineModel<string | object>('value');
  const { t } = useI18n();

  const editing = ref(false);
  const editable = computed(
    () => props.fieldConfig.editable && props.fieldConfig.readable && !props.fieldConfig.resourceFieldId
  );
  const required = computed(() => props.fieldConfig.rules.some((rule) => rule.key === FieldRuleEnum.REQUIRED));
  const requiredMessage = computed(() => t('formCreate.richText.required', { name: props.fieldConfig.name }));
  const nodes = computed(() => readRichText(value.value)?.content ?? []);

  // 分割线可以展示，但与 Web 一致，单独一条分割线不能满足必填校验。
  function hasValueNode(node: RichTextNode): boolean {
    if (node.type === 'text') return !!node.text.trim();
    if (node.type === 'image') return !!node.attrs?.src;
    return 'content' in node && !!node.content?.some(hasValueNode);
  }
  const hasValue = computed(() => nodes.value.some(hasValueNode));
  const fieldValue = computed(() => {
    if (!hasValue.value) return '';
    return typeof value.value === 'string' ? value.value : JSON.stringify(value.value);
  });
  const hasContent = computed(() => hasValue.value || nodes.value.some((node) => node.type === 'horizontalRule'));

  function open(event: Event) {
    if (editable.value && !(event.target as HTMLElement).closest('button, a')) editing.value = true;
  }

  function confirm(next: string) {
    value.value = next;
    emit('change', next);
    editing.value = false;
  }
</script>
