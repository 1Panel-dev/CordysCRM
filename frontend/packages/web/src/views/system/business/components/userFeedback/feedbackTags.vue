<template>
  <div v-if="reasons?.length" class="flex flex-wrap gap-[4px] py-[8px]">
    <CrmTag
      v-for="reason in reasons"
      :key="reason"
      size="small"
      theme="light"
      class="max-w-full"
      :type="reason === 'OTHER' ? 'warning' : 'default'"
    >
      {{ t(feedbackReasonLabels[reason]) }}
    </CrmTag>
  </div>
  <span v-else>—</span>
</template>

<script setup lang="ts">
  import { type AgentFeedbackReason, feedbackReasonLabels } from '@lib/shared/ai-chat/feedback';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmTag from '@/components/pure/crm-tag/index.vue';

  defineProps<{ reasons: AgentFeedbackReason[] }>();
  const { t } = useI18n();
</script>
