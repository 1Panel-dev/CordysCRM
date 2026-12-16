<template>
  <van-field
    readonly
    :label="fieldConfig.showLabel ? fieldConfig.name : ''"
    :name="fieldConfig.id"
    :model-value="value"
    :rules="
      required ? [{ required: true, message: t('formCreate.richText.required', { name: fieldConfig.name }) }] : []
    "
  >
    <template #input><CrmRichText :value="value" :approval-task-id="approvalTaskId" /></template>
  </van-field>
</template>

<script setup lang="ts">
  import { FieldRuleEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmRichText from '@/components/pure/crm-rich-text/index.vue';

  import type { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';

  const props = defineProps<{ fieldConfig: FormCreateField; value?: string; approvalTaskId?: string }>();
  const { t } = useI18n();
  const required = computed(() => props.fieldConfig.rules.some((rule) => rule.key === FieldRuleEnum.REQUIRED));
</script>
