<template>
  <CrmDrawer
    v-model:show="visible"
    resizable
    no-padding
    :width="800"
    :footer="false"
    :title="detailInfo?.name ?? ''"
    :view-size="formViewSize"
  >
    <template #titleLeft>
      <div class="text-[14px] font-normal">
        <CrmApprovalStatus
          v-if="showApprovalStatus"
          :status="detailInfo?.approvalStatus ?? ProcessStatusEnum.NONE"
          hide-if-no-status
        />
      </div>
    </template>
    <template #titleRight>
      <CrmOperationButton
        class="gap-[12px]"
        :not-show-divider="true"
        :group-list="detailActions.groupList"
        :more-list="detailActions.moreList"
        @select="handleSelect"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
        </template>
      </CrmOperationButton>
    </template>
    <div class="h-full bg-[var(--text-n9)] px-[16px] pt-[16px]">
      <CrmWorkflowCard
        v-model:stage="currentStatus"
        class="mb-[16px]"
        :formKey="FormDesignKeyEnum.ORDER"
        :stageConfig="stageConfig"
        is-limit-back
        is-no-resign-flow
        :readonly="!canUpdateStage"
        :back-stage-permission="['ORDER:UPDATE']"
        :source-id="sourceId"
        :operation-permission="['ORDER:UPDATE']"
        :update-api="updateOrderStage"
        :before-change-stage="handleBeforeChangeStage"
        @load-detail="handleSaved()"
      />
      <CrmCard v-if="showDetailTabs" no-content-padding hide-footer auto-height class="mb-[16px]">
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="line">
          <template #suffix>
            <CrmTabSetting
              v-if="showDetailTabs"
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.ORDER}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 186 : 106" no-content-padding>
        <div v-show="activeTab === 'order'" class="h-full">
          <CrmApprovalDetail
            v-if="visible"
            :comment-mention-id="props.commentMentionId"
            :form-key="FormDesignKeyEnum.ORDER"
            :source-id="props.sourceId"
            :refresh-key="approvalDetailRefreshKey"
            :approval-status="detailInfo?.approvalStatus"
            :readonly="props.readonly"
            left-loading
            @saveApproval="handleSaveApproval"
            @delete-approved="handleDeleteApproved"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="formDescriptionRef"
                :form-key="FormDesignKeyEnum.ORDER"
                :description-form-key="FormDesignKeyEnum.ORDER_SNAPSHOT"
                :source-id="props.sourceId"
                :refresh-key="refreshKey"
                refresh-form-config
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="!canUpdateStage"
                @init="handleInit"
                @open-contract-detail="handleOpenContractDrawer"
                @open-customer-detail="handleOpenCustomerDrawer"
                @refresh="emit('refresh')"
                @saved="handleSaved"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :approval-task-id="props.approvalTaskId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.ORDER, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense>
              <component :is="item.table.component" v-bind="item.table.props" :readonly="props.readonly" hideBoard />
            </Suspense>
          </div>
        </template>
      </CrmCard>
    </div>

    <CrmFormCreateDrawer
      v-model:visible="formCreateDrawerVisible"
      :form-key="FormDesignKeyEnum.ORDER"
      :source-id="props.sourceId"
      need-init-detail
      :link-form-key="FormDesignKeyEnum.ORDER"
      @saved="handleFormCreateSaved"
      @review="handleFormReview"
    />
    <ContractDetailDrawer
      v-model:visible="showContractDetailDrawer"
      :sourceId="activeSourceId"
      :readonly="props.readonly"
      @show-customer-drawer="handleOpenCustomerDrawer"
    />
    <customerOverviewDrawer v-model:show="showCustomerOverviewDrawer" :source-id="activeCustomerSourceId" />
    <openSeaOverviewDrawer
      v-model:show="showCustomerOpenseaOverviewDrawer"
      :source-id="activeCustomerSourceId"
      :pool-id="poolId"
      :hidden-columns="hiddenColumns"
    />
  </CrmDrawer>
</template>

<script lang="ts" setup>
  import { NButton, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import { CollaborationType } from '@lib/shared/models/customer';
  import { OpportunityStageConfig } from '@lib/shared/models/opportunity';
  import { OrderItem } from '@lib/shared/models/order';
  import { CluePoolItem, type FormConfig, type FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import ApprovalFieldEditor from '@/components/business/crm-approval/components/approvalFieldEditor.vue';
  import CrmApprovalDetail from '@/components/business/crm-approval/components/crm-approval-detail.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';
  import CrmWorkflowCard from '@/components/business/crm-workflow-card/index.vue';
  import ContractDetailDrawer from '@/views/contract/contract/components/detail.vue';
  import customerOverviewDrawer from '@/views/customer/components/customerOverviewDrawer.vue';
  import openSeaOverviewDrawer from '@/views/customer/components/openSeaOverviewDrawer.vue';

  import {
    deleteOrder,
    getChangeLogList,
    getOpenSeaOptions,
    getOrderFormConfig,
    getOrderStatusConfig,
    updateOrderStage,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import useOpenNewPage from '@/hooks/useOpenNewPage';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import { hasAnyPermission } from '@/utils/permission';

  import { FullPageEnum } from '@/enums/routeEnum';

  const props = defineProps<{
    sourceId: string;
    currentCustomerId?: string;
    readonly?: boolean;
    approvalTaskId?: string;
    commentMentionId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'delete'): void;
    (e: 'review', res: any): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([visible, () => props.sourceId]);

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();
  const detailInfo = ref();
  const formConfig = ref<FormConfig>();
  const detailTabConfig = ref<FormConfig>();
  const { openNewPage } = useOpenNewPage();

  const stageConfig = ref<OpportunityStageConfig>();
  async function initStageConfig() {
    try {
      stageConfig.value = await getOrderStatusConfig();
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function initDetailTabConfig() {
    // TODO: 确认 ORDER_SNAPSHOT 是否同步 detailTabs；若同步可移除此处额外的普通表单配置请求。
    try {
      const config = await getOrderFormConfig();
      detailTabConfig.value = config.formProp;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  watch(
    () => visible.value,
    (val) => {
      if (val) {
        initStageConfig();
        initDetailTabConfig();
      }
    },
    { immediate: true }
  );

  const currentStatus = ref<string>(stageConfig.value?.stageConfigList[0]?.id || '');
  const formViewSize = ref<FormViewSize>('large');
  function handleInit(type?: CollaborationType, name?: string, detail?: Record<string, any>, config?: FormConfig) {
    detailInfo.value = detail;
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
    if (detail) {
      currentStatus.value = detail.stage;
    }
  }

  const activeTab = ref('order');
  const { availableDetailTabIds } = useFormDetailTabAvailability(detailTabConfig, FormDesignKeyEnum.ORDER);
  const staticTabList = computed<TabContentItem[]>(() => [
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ]);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    detailTabConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'order', tab: t('module.order'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.ORDER);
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

  const refreshKey = ref(0);
  const approvalDetailRefreshKey = ref(0);
  function handleSaved() {
    refreshKey.value += 1;
    emit('refresh');
  }

  function handleFormCreateSaved(_res: any, isUpdateReview?: boolean) {
    if (isUpdateReview) {
      approvalDetailRefreshKey.value += 1;
    }
    handleSaved();
  }

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.ORDER,
  });

  const orderDetailDataActionMap = {
    edit: {
      key: 'edit',
      label: t('common.edit'),
      permission: ['ORDER:UPDATE'],
    },
    download: {
      label: t('common.download'),
      key: 'download',
      permission: ['ORDER:DOWNLOAD'],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      danger: true,
      permission: ['ORDER:DELETE'],
    },
  };

  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    updateExecute,
    deleteExecute,
    hasApprovalScopedPermission,
  } = useApprovalOperation<OrderItem>({
    formType: FormDesignKeyEnum.ORDER,
    dataActionMap: orderDetailDataActionMap,
    isDetail: true,
  });

  async function handleBeforeChangeStage() {
    return getUpdateReviewExtraParams(Boolean(detailInfo.value?.approved && updateExecute.value));
  }

  async function handleDelete(row: OrderItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('common.deleteConfirmContent'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteOrder(row.id);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          visible.value = false;
          emit('delete');
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  const canUpdateStage = computed(() => {
    if (props.readonly || !detailInfo.value) {
      return false;
    }

    return hasApprovalScopedPermission(detailInfo.value, ['ORDER:UPDATE']);
  });

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (!detailInfo.value) {
      return { groupList: [], moreList: [] };
    }

    const detailAction = resolveRowOperation(detailInfo.value);
    const filteredGroupList = props.readonly
      ? detailAction.groupList.filter((item) => item.key === 'download')
      : detailAction.groupList;
    const filteredMoreList = props.readonly
      ? detailAction.moreList.filter((item) => item.key === 'download')
      : detailAction.moreList;

    return {
      groupList: filteredGroupList.map((e) => {
        return {
          ...e,
          text: false,
          ghost: true,
          class: 'n-btn-outline-primary',
        };
      }),
      moreList: filteredMoreList,
    };
  });

  const formCreateDrawerVisible = ref(false);
  function handleEdit() {
    formCreateDrawerVisible.value = true;
  }

  function handleDownload(id: string) {
    openNewPage(FullPageEnum.FULL_PAGE_EXPORT_ORDER, { id });
  }

  function handleRevoke() {
    revokeByResourceId(props.sourceId, {
      onSuccess: async () => {
        await initApprovalPermission();
        handleSaved();
      },
    });
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: () => {
        handleSaved();
      },
    });
  }

  function handleReview() {
    reviewByResourceId(props.sourceId, {
      onSuccess: () => {
        handleSaved();
      },
    });
  }

  function handleSelect(key: string) {
    switch (key) {
      case 'review':
        handleReview();
        break;
      case 'revoke':
        handleRevoke();
        break;
      case 'edit':
        handleEdit();
        break;
      case 'download':
        handleDownload(props.sourceId);
        break;
      case 'delete':
        handleDelete(detailInfo.value);
        break;
      default:
        break;
    }
  }

  const showContractDetailDrawer = ref(false);
  const activeSourceId = ref<string>('');
  function handleOpenContractDrawer(params: { id: string }) {
    activeSourceId.value = params.id;
    showContractDetailDrawer.value = true;
  }

  const showCustomerOverviewDrawer = ref(false);
  const showCustomerOpenseaOverviewDrawer = ref(false);
  const poolId = ref<string>('');
  const activeCustomerSourceId = ref<string>('');
  function handleOpenCustomerDrawer(params: { customerId: string; inCustomerPool: boolean; poolId: string }) {
    if (props.currentCustomerId && params.customerId === props.currentCustomerId) {
      visible.value = false;
      return;
    }
    activeCustomerSourceId.value = params.customerId;
    if (params.inCustomerPool) {
      showCustomerOpenseaOverviewDrawer.value = true;
      poolId.value = params.poolId;
    } else {
      showCustomerOverviewDrawer.value = true;
    }
  }

  const openSeaOptions = ref<CluePoolItem[]>([]);

  async function initOpenSeaOptions() {
    if (hasAnyPermission(['CUSTOMER_MANAGEMENT_POOL:READ'])) {
      const res = await getOpenSeaOptions();
      openSeaOptions.value = res;
    }
  }

  const hiddenColumns = computed<string[]>(() => {
    const openSeaSetting = openSeaOptions.value.find((item) => item.id === poolId.value);
    return openSeaSetting?.fieldConfigs.filter((item) => !item.enable).map((item) => item.fieldId) || [];
  });

  const formDescriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();

  async function handleSaveApproval(callback: () => Promise<any>, _hasFieldPermission: boolean) {
    await callback();
    emit('approvalSuccess');
    refreshKey.value += 1;
    emit('refresh');
  }

  function handleDeleteApproved() {
    visible.value = false;
    emit('refresh');
  }

  onBeforeMount(() => {
    initOpenSeaOptions();
  });

  watch(
    () => visible.value,
    (val) => {
      if (val) {
        initApprovalPermission();
      } else {
        detailInfo.value = {};
      }
    }
  );
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.ORDER,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'order',
    refresh: () => formDescriptionRef.value?.initFormDescription(),
  });
</script>
