<template>
  <div class="flex w-full flex-wrap items-center gap-[12px]">
    <n-select
      class="export-config-select !w-[230px]"
      filterable
      :aria-label="t('exportConfig.label')"
      :value="config.activeId"
      :options="config.options"
      :render-label="renderOption"
      @update:value="handleConfigChange"
    />
    <n-button
      v-if="!config.current"
      text
      type="primary"
      :disabled="!config.fieldCount"
      @click="openNameModal('create')"
    >
      {{ t('exportConfig.save') }}
    </n-button>
    <template v-else-if="!config.modified">
      <n-button text type="primary" @click="openNameModal('rename')">{{ t('common.rename') }}</n-button>
      <n-button text type="error" @click="confirmDelete">{{ t('common.delete') }}</n-button>
    </template>
    <div v-else class="flex items-center gap-[12px]">
      <n-button text type="primary" :disabled="!config.fieldCount" @click="updateCurrent">
        {{ t('exportConfig.update') }}
      </n-button>
      <n-button text type="primary" :disabled="!config.fieldCount" @click="openNameModal('create')">
        {{ t('exportConfig.saveAs') }}
      </n-button>
    </div>
    <div v-if="config.modified" class="ml-auto flex items-center gap-[8px] text-[12px]" role="status">
      <span class="text-[var(--warning-yellow)]">{{ t('exportConfig.modified') }}</span>
      <n-button text size="small" type="primary" @click="config.select(config.activeId)">
        {{ t('exportConfig.restore') }}
      </n-button>
    </div>
    <span v-else-if="!config.fieldCount" class="text-[var(--warning-yellow)]" role="status">
      {{ t('exportConfig.unavailable') }}
    </span>
  </div>
  <CrmModal
    v-model:show="showNameModal"
    :title="modalTitle"
    :width="420"
    :positive-text="t('common.save')"
    :ok-loading="config.busy"
    @after-enter="nameInput?.select()"
    @confirm="saveName"
  >
    <n-form label-placement="left" label-width="auto" require-mark-placement="left">
      <n-form-item
        required
        :label="t('exportConfig.name')"
        :validation-status="error ? 'error' : undefined"
        :feedback="error"
      >
        <n-input
          ref="nameInput"
          v-model:value="name"
          :placeholder="t('exportConfig.placeholder')"
          :maxlength="30"
          show-count
          @update:value="error = ''"
          @keydown.enter="!$event.isComposing && saveName()"
        />
      </n-form-item>
    </n-form>
  </CrmModal>
</template>

<script setup lang="ts">
  import { InputInst, NButton, NEllipsis, NForm, NFormItem, NInput, NSelect, SelectOption, useMessage } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';

  import CrmModal from '@/components/pure/crm-modal/index.vue';

  import useModal from '@/hooks/useModal';

  import type { ExportConfigState } from '../useExportFieldCache';

  const props = defineProps<{ config: ExportConfigState }>();
  const { t } = useI18n();
  const { openModal } = useModal();
  const message = useMessage();

  function renderOption(option: SelectOption) {
    // 可搜索选择框的已选文本层默认忽略鼠标事件，且会继承父层的原生提示。
    return h(NEllipsis, { class: 'pointer-events-auto', title: '' }, () => String(option.label));
  }

  const showNameModal = ref(false);
  const nameInput = ref<InputInst>();
  const name = ref('');
  const error = ref('');
  const mode = ref<'create' | 'rename'>('create');
  const modalTitle = computed(() => {
    if (mode.value === 'rename') return t('exportConfig.rename');
    return props.config.current ? t('exportConfig.saveAs') : t('exportConfig.create');
  });

  function handleConfigChange(id: string) {
    props.config.select(id);
    const configName = props.config.current?.name ?? t('exportConfig.all');
    message.success(t('exportConfig.loaded', { name: configName }));
  }

  function openNameModal(action: 'create' | 'rename') {
    mode.value = action;
    name.value = action === 'rename' ? props.config.current?.name ?? '' : '';
    error.value = '';
    showNameModal.value = true;
  }

  async function saveName() {
    if (props.config.busy) return;
    const value = name.value.trim();
    const failure = value ? await props.config.save(mode.value, value) : t('common.nameNotNull');
    if (failure === null) return;
    error.value = failure;
    if (!error.value) showNameModal.value = false;
  }

  async function updateCurrent() {
    const failure = await props.config.save('update');
    if (failure) message.error(failure);
  }

  function confirmDelete() {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(props.config.current?.name) }),
      content: t('exportConfig.deleteTip'),
      positiveText: t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        const failure = await props.config.save('delete');
        if (failure === null) return false;
        if (failure) message.error(failure);
      },
    });
  }
</script>

<style lang="less" scoped>
  .export-config-select :deep(.n-base-selection-placeholder) {
    padding-right: var(--n-padding-single-right) !important;
  }
</style>
