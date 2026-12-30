<template>
  <div class="py-[8px] leading-[22px]">
    <div ref="content" class="whitespace-pre-wrap [overflow-wrap:anywhere]" :class="{ 'line-clamp-2': !expanded }">
      {{ text }}
    </div>
    <n-button
      v-if="overflow || expanded"
      type="primary"
      text
      size="small"
      :aria-expanded="expanded"
      @click="expanded = !expanded"
    >
      {{ t(expanded ? 'log.collapse' : 'log.showMore') }}
    </n-button>
  </div>
</template>

<script setup lang="ts">
  import { useResizeObserver } from '@vueuse/core';
  import { NButton } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';

  defineProps<{ text: string }>();
  const { t } = useI18n();
  const expanded = ref(false);
  const overflow = ref(false);
  const content = ref<HTMLElement>();

  useResizeObserver(content, ([{ target }]) => {
    overflow.value = target.scrollHeight > target.clientHeight;
  });
</script>
