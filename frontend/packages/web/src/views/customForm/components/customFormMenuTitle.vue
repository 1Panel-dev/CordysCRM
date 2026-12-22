<template>
  <div class="custom-form-menu-title flex w-full items-center">
    <n-ellipsis class="min-w-0 flex-1">{{ t('menu.customForm') }}</n-ellipsis>
    <n-button
      v-if="canCreateForm"
      text
      class="custom-form-add h-[26px] w-[20px] shrink-0"
      :title="t('customForm.create')"
      :aria-label="t('customForm.create')"
      @click.stop="openConfig()"
    >
      <CrmIcon type="iconicon_add" :size="16" />
    </n-button>
  </div>
</template>

<script setup lang="ts">
  import { NButton, NEllipsis } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import useCustomFormMenu from '../useCustomFormMenu';

  const { t } = useI18n();
  const { openConfig, canCreateForm } = useCustomFormMenu();
</script>
