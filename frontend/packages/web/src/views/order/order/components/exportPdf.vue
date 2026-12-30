<template>
  <div v-if="canDownload" class="bg-[var(--text-n9)]">
    <div class="detail-container">
      <div id="detail">
        <CrmFormDescription
          disable-data-source-links
          :form-key="FormDesignKeyEnum.ORDER_SNAPSHOT"
          readonly
          :source-id="sourceId"
          :loadingDescription="t('order.exportingPdf')"
          :column="2"
          :refresh-key="refreshId"
          label-width="auto"
          :one-line-value="false"
          :one-line-label="false"
          value-align="start"
          tooltip-position="top-start"
          @init="handleInit"
        />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
  import { ref } from 'vue';
  import { useRoute } from 'vue-router';
  import { useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { sleep } from '@lib/shared/method';
  import exportPDF from '@lib/shared/method/exportPdf';
  import { CollaborationType } from '@lib/shared/models/customer';

  import CrmFormDescription from '@/components/business/crm-form-description/index.vue';

  import { downloadOrder } from '@/api/modules';

  import { checkOrderDownload } from './useOrderDownload';

  const { t } = useI18n();

  const Message = useMessage();
  const route = useRoute();
  const sourceId = typeof route.query.id === 'string' ? route.query.id : '';
  const canDownload = ref(false);
  const refreshId = ref(0);

  // 直接打开或刷新下载页时，也必须先校验订单下载权限。
  onBeforeMount(async () => {
    if (sourceId) canDownload.value = await checkOrderDownload(sourceId);
  });

  async function handleInit(_type?: CollaborationType, _name?: string, detail?: Record<string, any>) {
    if (detail?.id !== sourceId) return;
    await nextTick();
    await sleep(300);
    try {
      await exportPDF(
        detail.name ?? t('module.order'),
        'detail',
        () => Message.success(t('opportunity.quotation.exportPdfSuccess')),
        () => downloadOrder(sourceId)
      );
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }
</script>

<style scoped lang="less">
  .detail-container {
    @apply flex justify-center;
    #detail {
      padding: 16px;
      width: 1190px;
      min-height: 100vh;
      background: var(--text-n10);
      page-break-inside: avoid;
      @apply overflow-x-auto;
      .crm-scroll-bar();
    }
  }
</style>
