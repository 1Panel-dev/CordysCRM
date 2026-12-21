<template>
  <CrmDrawer v-model:show="visible" resizable no-padding :footer="false" :title="title" :view-size="formViewSize">
    <template v-if="!props.readonly" #titleRight>
      <n-button
        v-permission="['CUSTOMER_MANAGEMENT_CONTACT:UPDATE']"
        type="primary"
        ghost
        class="n-btn-outline-primary"
        @click="emit('edit', props.sourceId)"
      >
        {{ t('common.edit') }}
      </n-button>
    </template>
    <div class="h-full bg-[var(--text-n9)] px-[16px] pt-[16px]">
      <CrmCard v-if="showDetailTabs" no-content-padding hide-footer auto-height class="mb-[16px]">
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="line">
          <template #suffix>
            <CrmTabSetting
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.CONTACT}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 80 : 0" no-content-padding>
        <div v-show="activeTab === 'contact'" class="h-full p-[24px]">
          <CrmFormDescription
            ref="formDescriptionRef"
            :form-key="FormDesignKeyEnum.CONTACT"
            :source-id="props.sourceId"
            :column="2"
            label-width="auto"
            value-align="start"
            tooltip-position="top-start"
            :readonly="props.readonly || !hasAnyPermission(['CUSTOMER_MANAGEMENT_CONTACT:UPDATE'])"
            @init="handleInit"
          />
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.CONTACT, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense><component :is="item.table.component" v-bind="item.table.props" hideBoard /></Suspense>
          </div>
        </template>
      </CrmCard>
    </div>
  </CrmDrawer>
</template>

<script lang="ts" setup>
  import { NButton } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { CollaborationType } from '@lib/shared/models/customer';
  import type { FormConfig, FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import { useAiDetailContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmFormDescription from '@/components/business/crm-form-description/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';

  import { getChangeLogList } from '@/api/modules';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';
  import { hasAnyPermission } from '@/utils/permission';

  const props = defineProps<{
    sourceId: string;
    readonly?: boolean;
  }>();
  const emit = defineEmits<{
    (e: 'edit', sourceId: string): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([visible, () => props.sourceId]);

  const { t } = useI18n();
  const formDescriptionRef = ref<InstanceType<typeof CrmFormDescription>>();
  const title = ref('');
  const formConfig = ref<FormConfig>();
  const formViewSize = ref<FormViewSize>('large');
  const setAiRecord = useAiDetailContext('contact', visible, () => props.sourceId);

  function handleInit(type?: CollaborationType, name?: string, _detail?: Record<string, any>, config?: FormConfig) {
    title.value = name || '';
    setAiRecord(_detail);
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
  }

  const activeTab = ref('contact');
  const { availableDetailTabIds } = useFormDetailTabAvailability(formConfig, FormDesignKeyEnum.CONTACT);
  const staticTabList = computed<TabContentItem[]>(() => [
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ]);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    formConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'contact', tab: t('crmFormDesign.contact'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.CONTACT);
      return table ? [{ tab, table }] : [];
    })
  );
  const settingTabList = ref<TabContentItem[]>([]);
  const tabList = computed<TabContentItem[]>(() =>
    settingTabList.value.length ? settingTabList.value : enabledDetailTabList.value
  );

  function initTabList(list: TabContentItem[]) {
    settingTabList.value = list;
  }

  watch(
    () => tabList.value,
    (list) => {
      if (!list.some((item) => item.name === activeTab.value)) {
        activeTab.value = list[0]?.name as string;
      }
    }
  );

  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.CONTACT,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'contact',
    refresh: () => formDescriptionRef.value?.refreshFormDescription(),
  });
</script>
