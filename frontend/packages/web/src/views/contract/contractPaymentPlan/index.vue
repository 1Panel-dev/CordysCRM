<template>
  <div ref="contractPaymentCardRef" class="h-full">
    <CrmCard no-content-padding hide-footer>
      <div class="h-full px-[16px] pt-[16px]">
        <PaymentTable :form-key="FormDesignKeyEnum.CONTRACT_PAYMENT" :fullscreen-target-ref="contractPaymentCardRef" />
      </div>
    </CrmCard>
  </div>
</template>

<script setup lang="ts">
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import PaymentTable from './components/paymentTable.vue';

  const contractPaymentCardRef = ref<HTMLElement | null>(null);
</script>
