<template>
  <CrmCard hide-footer :loading="loading">
    <FormTable
      v-if="activeForm"
      ref="formTableRef"
      :key="`${activeForm.id}-${activeForm.isAdmin}-${readOnly}`"
      :form-key="activeForm.id"
      :form-key-name="activeForm.name"
      :readonly="readOnly"
    />
    <div v-else-if="!loading" class="flex h-full items-center justify-center">
      <n-empty :description="t(loadFailed ? 'customForm.loadFailed' : 'customForm.tableNoDataTip')">
        <template #extra>
          <n-button v-if="loadFailed" @click="loadFormList">{{ t('common.retry') }}</n-button>
          <n-button v-else-if="canCreateForm" type="primary" @click="openConfig()">
            {{ t('customForm.create') }}
          </n-button>
        </template>
      </n-empty>
    </div>
  </CrmCard>
</template>

<script setup lang="ts">
  import { NButton, NEmpty } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import FormTable from './components/formTable.vue';

  import useCustomFormMenu from './useCustomFormMenu';

  const { t } = useI18n();
  const { activeForm, canCreateForm, loading, loadFailed, loadFormList, openConfig, onFormUpdated } =
    useCustomFormMenu();
  const readOnly = computed(() => !activeForm.value?.isAdmin && !activeForm.value?.hasCreateDataPermission);
  const formTableRef = ref<InstanceType<typeof FormTable>>();

  watch(activeForm, (form, previous) => {
    // 管理全部和管理本人都能新增数据，必须由数据接口重新判定可见范围。
    if (
      form &&
      form.id === previous?.id &&
      !form.isAdmin &&
      !previous.isAdmin &&
      form.hasCreateDataPermission &&
      previous.hasCreateDataPermission
    ) {
      formTableRef.value?.refreshPermissions();
    }
  });

  onFormUpdated((id) => {
    formTableRef.value?.init(id);
  });
</script>
