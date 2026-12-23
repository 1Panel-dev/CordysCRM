<template>
  <CrmCard hide-footer no-content-bottom-padding>
    <leadPoolTable :form-key="FormDesignKeyEnum.LEAD_POOL" />
  </CrmCard>
</template>

<script setup lang="ts">
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import leadPoolTable from './components/leadPoolTable.vue';
</script>

<style lang="less"></style>
