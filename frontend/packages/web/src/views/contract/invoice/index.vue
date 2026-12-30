<template>
  <div ref="invoiceCardRef" class="h-full">
    <CrmCard no-content-padding hide-footer>
      <div class="h-full px-[16px] pt-[16px]">
        <InvoiceTable :fullscreen-target-ref="invoiceCardRef" />
      </div>
    </CrmCard>
  </div>
</template>

<script setup lang="ts">
  import CrmCard from '@/components/pure/crm-card/index.vue';
  import InvoiceTable from './components/invoiceTable.vue';

  const invoiceCardRef = ref<HTMLElement | null>(null);
</script>
