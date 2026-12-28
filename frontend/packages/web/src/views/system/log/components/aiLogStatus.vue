<template>
  <span v-if="labels[status]" class="log-status" :class="status">
    <CrmIcon :type="icons[status]" :size="14" />
    {{ labels[status] }}
  </span>
  <span v-else>—</span>
</template>

<script setup lang="ts">
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { AiExecutionLogStatus } from '@lib/shared/models/system/log';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  defineProps<{ status: AiExecutionLogStatus }>();
  const { t } = useI18n();
  const labels = {
    success: t('common.success'),
    failed: t('common.fail'),
    partial: t('log.partial'),
    cancelled: t('log.cancelled'),
  };
  const icons = {
    success: 'iconicon_check_circle_filled',
    failed: 'iconicon_close_circle_filled',
    partial: 'iconicon_info_circle_filled',
    cancelled: 'iconicon_info_circle',
  } as const;
</script>

<style scoped lang="less">
  .log-status {
    display: inline-flex;
    flex-shrink: 0;
    align-items: center;
    gap: 5px;
    padding: 0 9px;
    font-size: 13px;
    font-weight: 500;
    border-radius: 12px;
    line-height: 24px;
    vertical-align: middle;
    &.success {
      color: var(--success-0);
      background: var(--success-5);
    }
    &.failed {
      color: var(--error-0);
      background: var(--error-5);
    }
    &.partial {
      color: var(--warning-0);
      background: var(--warning-5);
    }
    &.cancelled {
      color: var(--text-n2);
      background: var(--text-n9);
    }
  }
</style>
