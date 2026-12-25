<template>
  <div class="flex h-full flex-col overflow-hidden bg-[var(--text-n10)]">
    <van-nav-bar class="shrink-0" :border="false">
      <template #left>
        <button type="button" class="p-[6px]" :aria-label="t('aiChat.history')" @click="showHistory = true">
          <CrmIcon name="iconview-list" width="22px" height="22px" />
        </button>
        <button type="button" class="p-[6px]" :aria-label="t('common.close')" @click="handleBack">
          <CrmIcon name="iconicon_close" width="20px" height="20px" />
        </button>
      </template>
      <template #title>
        <AiMobileModelSelector />
      </template>
      <template #right>
        <button type="button" class="p-[6px]" :aria-label="t('aiChat.newConversation')" @click="handleNewConversation">
          <CrmIcon name="iconicon_add" width="22px" height="22px" />
        </button>
      </template>
    </van-nav-bar>

    <AiChatProvider v-if="runtime" :key="activeRuntimeKey" :runtime="runtime">
      <main class="min-h-0 flex-1 overflow-hidden">
        <AiMobileThread :scroll-to-bottom-key="activeHistoryId" @prompt="composer?.applyPrompt($event)" />
      </main>

      <AiMobileConfirmDialog v-if="pendingConfirm" :key="pendingConfirm.dialogId" :confirm="pendingConfirm" />

      <AiMobileComposer v-show="!pendingConfirm || pendingConfirm.confirmation" ref="composer" :model="selectedModel" />

      <AiMobileHistoryDrawer
        v-model:show="showHistory"
        :items="historyItems"
        :active-id="activeHistoryId"
        :loading="historyLoading"
        :load-error="historyLoadFailed"
        :no-more="historyNoMore"
        :running-ids="runningHistoryIds"
        @search="searchHistory"
        @reach-bottom="loadMoreHistory"
        @click="openHistoryConversation"
        @delete="deleteHistoryConversation"
        @rename="handleHistoryRename"
        @new="handleHistoryNewConversation"
      />
    </AiChatProvider>
  </div>
</template>

<script setup lang="ts">
  import { onBeforeUnmount, onMounted, ref } from 'vue';
  import { useRoute, useRouter } from 'vue-router';
  import { showFailToast } from 'vant';

  import { AiChatProvider, useAgentChatWorkbench } from '@lib/shared/ai-chat';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import AiMobileComposer from '@/components/business/ai-chat/components/AiMobileComposer.vue';
  import AiMobileConfirmDialog from '@/components/business/ai-chat/components/AiMobileConfirmDialog.vue';
  import AiMobileHistoryDrawer from '@/components/business/ai-chat/components/AiMobileHistoryDrawer.vue';
  import AiMobileModelSelector from '@/components/business/ai-chat/components/AiMobileModelSelector.vue';
  import AiMobileThread from '@/components/business/ai-chat/components/AiMobileThread.vue';
  import useAiModelOptions from '@/components/business/ai-chat/composables/useAiModelOptions';
  import { consumeAiMobileChatInitialPayload } from '@/components/business/ai-chat/utils/initialPayload';

  import {
    cancelAgentChat,
    confirmAgentChat,
    deleteAgentConversation,
    getAgentChatStatus,
    getAgentConversationDetail,
    getAgentConversationPage,
    reconnectAgentChat,
    renameAgentConversation,
    streamAgentChat,
  } from '@/api/modules';

  const { t } = useI18n();
  const router = useRouter();
  const route = useRoute();
  const { selectedModel, loadModelOptions } = useAiModelOptions();

  const showHistory = ref(false);
  const composer = ref<InstanceType<typeof AiMobileComposer>>();
  const {
    runtime,
    activeHistoryId,
    activeRuntimeKey,
    historyItems,
    historyLoading,
    historyLoadFailed,
    historyNoMore,
    runningHistoryIds,
    pendingConfirm,
    createConversation,
    loadHistory,
    loadMoreHistory,
    searchHistory,
    openHistoryConversation,
    deleteHistoryConversation,
    renameHistoryConversation,
    clear,
  } = useAgentChatWorkbench({
    historyPageSize: 20,
    apis: {
      streamAgentChat,
      reconnectAgentChat,
      getAgentChatStatus,
      cancelAgentChat,
      confirmAgentChat,
      getAgentConversationPage,
      getAgentConversationDetail,
      deleteAgentConversation,
      renameAgentConversation,
    },
    onError(error) {
      showFailToast(error.message || t('common.operationFailed'));
    },
  });

  function handleBack() {
    router.back();
  }

  function handleNewConversation() {
    createConversation();
  }

  function handleHistoryNewConversation() {
    createConversation();
    showHistory.value = false;
  }

  function handleHistoryRename(conversationId: string, title: string, done: () => void): void {
    renameHistoryConversation(conversationId, title).finally(done);
  }

  const initialPayload = consumeAiMobileChatInitialPayload();
  watch(
    runtime,
    (active) => {
      if (active && !activeHistoryId.value) active.state.pageContext.value = initialPayload?.pageContext;
    },
    { flush: 'sync' }
  );

  let initialPromptSubmitted = false;
  async function submitInitialPrompt() {
    if (initialPromptSubmitted) {
      return;
    }

    const prompt = String(route.query.prompt ?? '').trim(); // 从 URL 里取 prompt

    if (!initialPayload?.content && !initialPayload?.attachments?.length && !prompt) {
      return;
    }

    initialPromptSubmitted = true;
    const chatRuntime = runtime.value ?? createConversation();

    await chatRuntime.submit({
      content: initialPayload?.content || prompt,
      attachments: initialPayload?.attachments,
      options: { model: selectedModel.value ?? undefined, context: initialPayload?.pageContext },
    });
  }

  onMounted(async () => {
    createConversation();
    await loadModelOptions();
    await loadHistory({ reset: true });
    await submitInitialPrompt();
  });

  onBeforeUnmount(() => {
    clear();
  });
</script>
