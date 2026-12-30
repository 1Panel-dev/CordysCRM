<template>
  <CrmModal
    v-model:show="showModal"
    :title="t('system.business.modelSettings.routeStrategy')"
    :width="680"
    :positive-text="t('common.save')"
    :ok-loading="loading"
    :ok-button-props="{ disabled: props.readonly || !strategy }"
    @confirm="save"
  >
    <n-form v-if="strategy" label-placement="top">
      <n-form-item :label="t('system.business.modelSettings.defaultModel')">
        <n-select
          :value="strategy.chatModels[0] || null"
          clearable
          :disabled="props.readonly || loading"
          :fallback-option="fallbackModelOption"
          :options="modelOptions"
          :placeholder="t('common.pleaseSelect')"
          @update:value="strategy.chatModels[0] = $event ?? ''"
        />
      </n-form-item>
      <n-form-item :label="t('system.business.modelSettings.backupChatModel')">
        <n-select
          :value="strategy.chatModels[1] || null"
          clearable
          :disabled="props.readonly || loading"
          :fallback-option="fallbackModelOption"
          :options="modelOptions"
          :placeholder="t('common.pleaseSelect')"
          @update:value="strategy.chatModels[1] = $event ?? ''"
        />
      </n-form-item>
      <n-form-item :label="t('system.business.modelSettings.taskModel')">
        <n-select
          :value="strategy.taskModels[0] || null"
          clearable
          :disabled="props.readonly || loading"
          :fallback-option="fallbackModelOption"
          :options="modelOptions"
          :placeholder="t('common.pleaseSelect')"
          @update:value="strategy.taskModels[0] = $event ?? ''"
        />
      </n-form-item>
      <p class="text-[var(--text-n4)]">{{ t('system.business.modelSettings.modelSelectionTip') }}</p>
    </n-form>
  </CrmModal>
</template>

<script setup lang="ts">
  import { NForm, NFormItem, NSelect, useMessage } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiModelRouteStrategy } from '@lib/shared/models/system/aiModel';

  import CrmModal from '@/components/pure/crm-modal/index.vue';

  import { getAiModelOptions, getAiModelRouteStrategy, updateAiModelRouteStrategy } from '@/api/modules';

  import type { SelectOption } from 'naive-ui';

  const showModal = defineModel<boolean>('show', {
    required: true,
    default: false,
  });

  const props = withDefaults(
    defineProps<{
      readonly?: boolean;
    }>(),
    {
      readonly: false,
    }
  );

  const { t } = useI18n();
  const Message = useMessage();

  const loading = ref(false);
  const modelOptions = ref<SelectOption[]>([]);

  const strategy = ref<AiModelRouteStrategy>();

  function fallbackModelOption(value: string | number): SelectOption {
    return {
      label: t('common.optionNotExist'),
      value,
    };
  }

  watch(showModal, async (visible, _, onCleanup) => {
    strategy.value = undefined;
    if (!visible) return;
    let active = true;
    onCleanup(() => {
      active = false;
    });
    loading.value = true;
    try {
      const [current, models] = await Promise.all([getAiModelRouteStrategy(), getAiModelOptions()]);
      if (!active) return;
      modelOptions.value = models.map((model) => ({ label: model.name, value: model.id }));
      // 保留所有候选顺序和历史 fallback 值，只编辑界面展示的三个位置。
      strategy.value = current;
    } catch {
      if (active) showModal.value = false;
    } finally {
      if (active) loading.value = false;
    }
  });

  async function save() {
    if (props.readonly || loading.value || !strategy.value) return;
    const { chatModels, taskModels, fallback } = strategy.value;
    try {
      loading.value = true;
      await updateAiModelRouteStrategy({ chatModels, taskModels, fallback });
      Message.success(t('common.saveSuccess'));
      showModal.value = false;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    } finally {
      loading.value = false;
    }
  }
</script>
