<template>
  <CrmModal
    v-model:show="showModal"
    :title="title"
    :width="680"
    :positive-text="t('aiChat.confirmExecute')"
    :negative-text="t('aiChat.confirmCancel')"
    :ok-loading="submitting"
    :ok-button-props="{ disabled: !response }"
    @confirm="handleConfirm"
    @cancel="handleCancel"
  >
    <n-alert type="warning" :show-icon="true" class="mb-[16px] text-[16px]">
      {{ t('aiChat.confirmWarning') }}
    </n-alert>

    <div v-for="(item, index) in confirmItems" :key="index" class="[&+&]:mt-[16px]">
      <AiConfirmDetails v-if="item.prompt" :item="item" />
      <div v-if="item.hint" class="mt-[6px] text-[12px] text-[var(--text-n2)]">{{ item.hint }}</div>
    </div>
  </CrmModal>
</template>

<script setup lang="ts">
  import { NAlert, useMessage } from 'naive-ui';

  import { useAiChatRuntime } from '@lib/shared/ai-chat';
  import AiConfirmDetails from '@lib/shared/ai-chat/AiConfirmDetails.vue';
  import useAiConfirmation from '@lib/shared/ai-chat/composables/useAiConfirmation';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AgentChatConfirmData, AgentChatConfirmRequest } from '@lib/shared/models/ai';

  import CrmModal from '@/components/pure/crm-modal/index.vue';

  const props = defineProps<{
    confirm: AgentChatConfirmData;
  }>();

  const { t } = useI18n();
  const Message = useMessage();
  const runtime = useAiChatRuntime();

  const showModal = ref(true);
  const submitting = ref(false);
  const closeHandled = ref(false);
  const { title, confirmItems, response } = useAiConfirmation(() => props.confirm);

  async function submitConfirm(request: AgentChatConfirmRequest) {
    if (submitting.value) {
      return;
    }

    try {
      submitting.value = true;
      await runtime.confirm(props.confirm, request);
      closeHandled.value = true;
      showModal.value = false;
    } catch (error) {
      Message.error((error instanceof Error && error.message) || t('common.operationFailed'));
      showModal.value = true;
    } finally {
      submitting.value = false;
    }
  }

  async function handleConfirm() {
    if (response.value) await submitConfirm(response.value);
  }

  async function handleCancel() {
    await submitConfirm({ outcome: 'CANCELLED', answers: {} });
  }

  watch(
    () => props.confirm,
    () => {
      submitting.value = false;
      closeHandled.value = false;
      showModal.value = true;
    },
    { immediate: true }
  );

  watch(showModal, (value) => {
    if (!value && !submitting.value && !closeHandled.value) {
      handleCancel();
    }
  });
</script>
