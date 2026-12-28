<template>
  <div class="log-text">{{ preview || '—' }}</div>
  <n-button v-if="text && text.length > limit" text type="primary" class="mt-[8px]" @click="expanded = !expanded">
    {{ t(expanded ? 'log.collapse' : 'log.showMore') }}
  </n-button>
</template>

<script setup lang="ts">
  import { NButton } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  const props = defineProps<{ text?: string; limit: number }>();
  const { t } = useI18n();
  const expanded = ref(false);
  const preview = computed(() => {
    const value = props.text ?? '';
    if (expanded.value || value.length <= props.limit) return value;
    return `${value.slice(0, props.limit).replace(/[\uD800-\uDBFF]$/, '')}…`;
  });
</script>

<style scoped lang="less">
  .log-text {
    padding: 12px 16px;
    border-radius: var(--border-radius-medium);
    white-space: pre-wrap;
    background: var(--text-n9);
  }
</style>
