<template>
  <div class="ai-mobile-model-selector">
    <button
      type="button"
      class="ai-mobile-model-selector__trigger"
      :aria-expanded="showPicker"
      @click="showPicker = true"
    >
      <span class="font-semibold">CORDYS AI</span>
      <span class="flex min-w-0 items-center text-[12px] font-normal text-[var(--text-n2)]">
        <span class="truncate">{{ selectedModel?.name || t('aiChat.model') }}</span>
        <CrmIcon
          :name="showPicker ? 'iconicon_chevron_up' : 'iconicon_chevron_down'"
          width="14px"
          height="14px"
          color="var(--text-n2)"
          class="shrink-0"
        />
      </span>
    </button>

    <van-popup v-model:show="showPicker" teleport="body" round position="bottom" @open="onPickerOpen">
      <div class="p-[16px]">
        <van-tabs v-model:active="activeModelSource">
          <van-tab :title="t('aiChat.personalModel')" name="personal" />
          <van-tab :title="t('aiChat.systemModel')" name="system" />
        </van-tabs>

        <div class="mt-[12px] max-h-[45vh] overflow-y-auto">
          <div v-if="loading" class="flex h-[120px] items-center justify-center">
            <van-loading color="var(--primary-8)" />
          </div>

          <template v-else-if="activeModelOptions.length">
            <button
              v-for="model in activeModelOptions"
              :key="model.id"
              type="button"
              :aria-pressed="selectedModel?.id === model.id"
              class="ai-mobile-model-selector__option"
              :class="{ 'ai-mobile-model-selector__option--active': selectedModel?.id === model.id }"
              @click="handleSelect(model)"
            >
              <span class="truncate">{{ model.name }}</span>
              <CrmIcon
                v-if="selectedModel?.id === model.id"
                name="iconicon_check"
                width="16px"
                height="16px"
                color="var(--primary-8)"
              />
            </button>
          </template>

          <van-empty v-else :description="t('aiChat.noModel')" :image-size="72" class="py-[16px]" />
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
  import { computed, onMounted, ref } from 'vue';

  import type { AiChatModel, AiChatModelSource } from '@lib/shared/ai-chat';
  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import useAiModelOptions from '../composables/useAiModelOptions';

  const { t } = useI18n();
  const { modelOptions, selectedModel, loading, loadModelOptions, selectModel } = useAiModelOptions();

  const showPicker = ref(false);
  const activeModelSource = ref<AiChatModelSource>('personal');
  const activeModelOptions = computed(() =>
    modelOptions.value.filter((model) => model.source === activeModelSource.value)
  );

  function syncActiveSource(): void {
    if (selectedModel.value) {
      activeModelSource.value = selectedModel.value.source;
      return;
    }

    if (!activeModelOptions.value.length && modelOptions.value.length) {
      activeModelSource.value = modelOptions.value[0].source;
    }
  }

  function handleSelect(model: AiChatModel): void {
    selectModel(model);
    activeModelSource.value = model.source;
    showPicker.value = false;
  }

  async function onPickerOpen(): Promise<void> {
    if (!modelOptions.value.length) await loadModelOptions();
    syncActiveSource();
  }

  onMounted(async () => {
    await loadModelOptions();
    syncActiveSource();
  });
</script>

<style scoped lang="less">
  .ai-mobile-model-selector {
    display: flex;
    justify-content: center;
    align-items: center;
    height: 42px;
    background: var(--text-n10);
  }
  .ai-mobile-model-selector__trigger {
    display: inline-flex;
    flex-direction: column;
    justify-content: center;
    align-items: center;
    overflow: hidden;
    padding: 0 4px;
    max-width: min(180px, 40vw);
    height: 42px;
    font-size: 14px;
    color: var(--text-n1);
    line-height: 18px;
    > span {
      max-width: 100%;
    }
  }
  .ai-mobile-model-selector__option {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 0 12px;
    width: 100%;
    height: 44px;
    border-radius: 6px;
    text-align: left;
    background: transparent;
    gap: 12px;
    line-height: 22px;
  }
  .ai-mobile-model-selector__option--active {
    color: var(--primary-8);
    background: var(--primary-7);
  }
</style>
