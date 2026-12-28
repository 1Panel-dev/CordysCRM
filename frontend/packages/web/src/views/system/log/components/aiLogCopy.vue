<template>
  <n-button
    v-if="text"
    text
    size="small"
    :title="t('common.copy')"
    :aria-label="t('log.copyValue', { label })"
    class="copy-btn"
    @click="legacyCopy(text)"
  >
    <template #icon><CrmIcon type="iconicon_file_copy" :size="15" /></template>
    <span v-if="!compact">{{ t('common.copy') }}</span>
  </n-button>
</template>

<script setup lang="ts">
  import { NButton } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  import useLegacyCopy from '@/hooks/useLegacyCopy';

  defineProps<{ text?: string; label: string; compact?: boolean }>();
  const { t } = useI18n();
  const { legacyCopy } = useLegacyCopy('.ai-log-body');
</script>

<style scoped lang="less">
  .copy-btn {
    flex-shrink: 0;
    font-weight: 400;
    color: var(--text-n3);
    &:hover {
      color: var(--primary-0);
    }
  }
</style>
