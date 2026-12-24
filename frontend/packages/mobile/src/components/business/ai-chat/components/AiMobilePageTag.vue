<template>
  <van-tag
    class="max-w-full !rounded-[8px] !px-[9px] !py-[3px] !text-[12px] !leading-[20px]"
    color="var(--primary-7)"
    text-color="var(--primary-8)"
    :closeable="closeable"
    @close="emit('close')"
  >
    <CrmIcon
      class="mr-[6px] shrink-0"
      :name="context.selected?.length ? 'iconicon_check' : 'iconicon_view_module'"
      width="14px"
      height="14px"
      color="var(--primary-8)"
    />
    <span class="min-w-0 whitespace-normal [overflow-wrap:anywhere]">{{ describePage(context) }}</span>
  </van-tag>
</template>

<script setup lang="ts">
  import { useAiBusiness } from '@lib/shared/ai-chat';
  import type { AiBusinessContext } from '@lib/shared/models/ai';

  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';

  defineProps<{ context: AiBusinessContext; closeable?: boolean }>();
  const emit = defineEmits<{ close: [] }>();
  const { describePage } = useAiBusiness();
</script>
