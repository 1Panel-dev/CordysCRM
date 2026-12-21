<template>
  <CrmDrawer v-model:show="visible" resizable no-padding :footer="false" :title="title" :view-size="formViewSize">
    <template #titleLeft>
      <div class="text-[14px]b flex items-center gap-[8px] font-normal">
        <CrmApprovalStatus
          v-if="showApprovalStatus"
          :status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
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
        @select="handleButtonClick"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
        </template>
      </CrmOperationButton>
    </template>
    <div class="h-full bg-[var(--text-n9)] p-[16px]">
      <CrmWorkflowCard
        v-model:stage="currentStatus"
        class="mb-[16px]"
        :stageConfig="stageConfig"
        :formKey="FormDesignKeyEnum.CONTRACT"
        is-limit-back
        is-no-resign-flow
        :readonly="!canUpdateStage"
        :back-stage-permission="['CONTRACT:UPDATE']"
        :source-id="sourceId"
        :operation-permission="['CONTRACT:UPDATE']"
        :update-api="updateContractStage"
        :before-change-stage="handleBeforeChangeStage"
        @load-detail="handleSaved()"
      />
      <CrmCard v-if="showDetailTabs" no-content-padding hide-footer auto-height class="mb-[16px]">
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="tabList" type="line">
          <template #suffix>
            <CrmTabSetting
              v-if="showDetailTabs"
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.CONTRACT}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>

      <CrmCard contentHeight="100%" hide-footer :special-height="showDetailTabs ? 170 : 90" no-content-padding>
        <!-- 需要用到 detailInfo 所以这里不用 v-if -->
        <div v-show="activeTab === 'contract'" class="h-full">
          <CrmApprovalDetail
            v-if="visible"
            :comment-mention-id="props.commentMentionId"
            :form-key="FormDesignKeyEnum.CONTRACT"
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
                :form-key="FormDesignKeyEnum.CONTRACT_SNAPSHOT"
                :source-id="props.sourceId"
                :column="2"
                :refresh-key="refreshKey"
                refresh-form-config
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="!canUpdateStage"
                :is-contract-table-detail="props.isContractTableDetail"
                :disable-customer-link="props.disableCustomerLink"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                @init="handleInit"
                @open-customer-detail="emit('showCustomerDrawer', $event)"
                @open-opportunity-detail="openOpportunityDetail"
                @open-quotation-detail="openQuotationDetail"
                @refresh="emit('refresh')"
                @saved="handleApprovalFieldsSaved"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <div v-if="activeTab === 'payment'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <PaymentTable
              :table-key="TableKeyEnum.CONTRACT_DETAIL_PAYMENT_PLAN"
              :form-key="FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT"
              :sourceId="props.sourceId"
              :sourceName="title"
              :readonly="props.readonly"
              isContractTab
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CONTRACT"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'paymentRecord'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <PaymentRecordTable
              :table-key="TableKeyEnum.CONTRACT_DETAIL_PAYMENT_RECORD"
              :form-key="FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD"
              :sourceId="props.sourceId"
              :sourceName="title"
              :readonly="props.readonly"
              isContractTab
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CONTRACT"
              @refresh="handleSaved()"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'invoice'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <InvoiceTable
              :sourceId="props.sourceId"
              :sourceName="title"
              :readonly="props.readonly"
              is-contract-tab
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CONTRACT"
              @open-business-title-drawer="showBusinessTitleDetail"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'order'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <OrderTable
              :formKey="FormDesignKeyEnum.CONTRACT_ORDER"
              :sourceId="props.sourceId"
              :sourceName="title"
              :readonly="props.readonly"
              is-contract-tab
              :detail-tab-statistic-form-key="FormDesignKeyEnum.CONTRACT"
              :detail-tab-statistic-query="orderTabStatisticQuery"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CONTRACT"
              @open-customer-drawer="emit('showCustomerDrawer', $event)"
            />
          </Suspense>
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :approval-task-id="props.approvalTaskId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.CONTRACT, params)"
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
      :source-id="activeSourceId"
      :form-key="activeFormKey"
      :need-init-detail="needInitDetail"
      :initial-source-name="initialSourceName"
      :link-form-key="FormDesignKeyEnum.CONTRACT"
      :link-form-info="linkFormInfo"
      @saved="handleFormCreateSaved"
      @review="handleFormReview"
    />
    <QuotationDetailDrawer
      v-model:visible="showQuotationDetailDrawer"
      :source-id="activeQuotationSourceId"
      @edit="handleEditQuotation"
      @refresh="handleSaved()"
    />
    <OptOverviewDrawer
      v-model:show="showOptOverviewDrawer"
      :detail="activeOpportunity"
      :readonly="props.readonly"
      @refresh="handleSaved()"
      @open-customer-drawer="emit('showCustomerDrawer', $event)"
    />
  </CrmDrawer>
</template>

<script lang="ts" setup>
  import { NButton, useMessage } from 'naive-ui';

  import { ContractStatusEnum } from '@lib/shared/enums/contractEnum';
  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import { characterLimit } from '@lib/shared/method';
  import type { ContractItem } from '@lib/shared/models/contract';
  import { CollaborationType } from '@lib/shared/models/customer';
  import { OpportunityStageConfig } from '@lib/shared/models/opportunity';
  import type { FormConfig, FormViewSize } from '@lib/shared/models/system/module';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmDrawer from '@/components/pure/crm-drawer/index.vue';
  import CrmIcon from '@/components/pure/crm-icon-font/index.vue';
  import type { ActionsItem } from '@/components/pure/crm-more-action/type';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import { useAiDetailContext } from '@/components/business/ai-chat/composables/useAiPageContext';
  import ApprovalFieldEditor from '@/components/business/crm-approval/components/approvalFieldEditor.vue';
  import CrmApprovalDetail from '@/components/business/crm-approval/components/crm-approval-detail.vue';
  import CrmApprovalStatus from '@/components/business/crm-approval/components/crm-approval-status.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';
  import CrmWorkflowCard from '@/components/business/crm-workflow-card/index.vue';
  import PaymentTable from '@/views/contract/contractPaymentPlan/components/paymentTable.vue';
  import PaymentRecordTable from '@/views/contract/contractPaymentRecord/components/paymentTable.vue';
  import InvoiceTable from '@/views/contract/invoice/components/invoiceTable.vue';
  import OptOverviewDrawer from '@/views/opportunity/components/optOverviewDrawer.vue';
  import QuotationDetailDrawer from '@/views/opportunity/components/quotation/detail.vue';
  import OrderTable from '@/views/order/order/components/orderTable.vue';

  import {
    deleteContract,
    getChangeLogList,
    getContractFormConfig,
    getContractStatusConfig,
    updateContractStage,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';

  const props = defineProps<{
    sourceId: string;
    readonly?: boolean;
    isContractTableDetail?: boolean;
    disableCustomerLink?: boolean;
    approvalTaskId?: string;
    commentMentionId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'approvalSuccess'): void;
    (e: 'refresh'): void;
    (e: 'delete'): void;
    (e: 'showCustomerDrawer', params: { customerId: string; inCustomerPool: boolean; poolId: string }): void;
    (e: 'openBusinessTitleDrawer', params: { id: string }): void;
  }>();

  const visible = defineModel<boolean>('visible', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([visible, () => props.sourceId]);

  const Message = useMessage();
  const { openModal } = useModal();
  const { t } = useI18n();
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();
  const title = ref('');
  const detailInfo = ref();
  const detailTabConfig = ref<FormConfig>();

  const activeTab = ref('contract');

  const staticTabList: TabContentItem[] = [
    {
      name: 'payment',
      tab: t('module.paymentPlan'),
      enable: true,
      permission: ['CONTRACT_PAYMENT_PLAN:READ'],
      internalKey: 'CONTRACT_PAYMENT_PLAN',
    },
    {
      name: 'paymentRecord',
      tab: t('module.paymentRecord'),
      enable: true,
      permission: ['CONTRACT_PAYMENT_RECORD:READ'],
      internalKey: 'CONTRACT_PAYMENT_RECORD',
    },
    {
      name: 'invoice',
      tab: t('module.invoice'),
      enable: true,
      permission: ['CONTRACT_INVOICE:READ'],
      internalKey: 'CONTRACT_INVOICE',
    },
    {
      name: 'order',
      tab: t('module.order'),
      enable: true,
      permission: ['ORDER:READ'],
      internalKey: 'CONTRACT_ORDER',
    },
    { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
  ];
  const { availableDetailTabIds } = useFormDetailTabAvailability(detailTabConfig, FormDesignKeyEnum.CONTRACT);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    detailTabConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'contract', tab: t('module.contract'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  // 内置订单标签的关联表单、关联字段取自已保存表单配置，金额统计走详情标签专用接口。
  const orderTabStatisticQuery = computed(() => {
    const tab = detailTabConfig.value?.detailTabs?.find((item) => item.internalKey === 'CONTRACT_ORDER');
    if (!tab?.relatedForm?.id || !tab.relatedField?.id) return undefined;
    return { relatedFormId: tab.relatedForm.id, relatedFieldId: tab.relatedField.id };
  });
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.CONTRACT);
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

  function createContractDetailActionMap(row: ContractItem) {
    return {
      edit: {
        label: t('common.edit'),
        key: 'edit',
        permission: ['CONTRACT:UPDATE'],
      },
      paymentRecord: {
        label: t('contract.payment'),
        key: 'paymentRecord',
        permission: ['CONTRACT:PAYMENT'],
        disabled: !row.amount || row.alreadyPayAmount >= row.amount,
        tooltipContent: row.alreadyPayAmount >= row.amount ? t('contract.noPaymentRequired') : undefined,
      },
      delete: {
        label: t('common.delete'),
        key: 'delete',
        danger: true,
        permission: ['CONTRACT:DELETE'],
      },
    };
  }

  const {
    initApprovalPermission,
    resolveRowOperation,
    enableApproval,
    showApprovalStatus,
    updateExecute,
    deleteExecute,
    approvalPermissionReady,
    hasApprovalScopedPermission,
  } = useApprovalOperation<ContractItem>({
    formType: FormDesignKeyEnum.CONTRACT,
    dataActionMap: createContractDetailActionMap,
    isDetail: true,
    identityResolver: {
      isApplicant: (row, currentUserId) => row.createUser === currentUserId,
    },
    specialActionFilter: (row, actionKeys) => {
      if (row.stage !== ContractStatusEnum.VOID) {
        return actionKeys;
      }

      return actionKeys.filter((key) => {
        if (key === 'paymentRecord') {
          return false;
        }

        if (!enableApproval.value && key === 'edit') {
          return false;
        }

        return true;
      });
    },
  });

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (props.readonly || !detailInfo.value) {
      return { groupList: [], moreList: [] };
    }

    const detailAction = resolveRowOperation(detailInfo.value);
    return {
      ...detailAction,
      groupList: detailAction.groupList.map((e) => {
        return {
          ...e,
          text: false,
          ghost: true,
          class: 'n-btn-outline-primary',
        };
      }),
    };
  });
  const stageConfig = ref<OpportunityStageConfig>();
  const currentStatus = ref<string>(stageConfig.value?.stageConfigList[0]?.id || '');
  const formViewSize = ref<FormViewSize>('large');
  const setAiRecord = useAiDetailContext(
    'contract',
    visible,
    () => props.sourceId,
    () => approvalPermissionReady.value && hasApprovalScopedPermission(detailInfo.value, ['CONTRACT:READ'])
  );
  function handleInit(type?: CollaborationType, name?: string, detail?: Record<string, any>, config?: FormConfig) {
    title.value = name || '';
    detailInfo.value = detail ?? {};
    setAiRecord(detail);
    formViewSize.value = config?.viewSize || 'large';
    if (detail) {
      currentStatus.value = detail.stage;
    }
  }

  const formCreateDrawerVisible = ref(false);
  const needInitDetail = ref(true);
  const initialSourceName = ref('');
  const activeFormKey = ref(FormDesignKeyEnum.CONTRACT);
  const activeSourceId = ref('');

  function handleEdit() {
    needInitDetail.value = true;
    initialSourceName.value = '';
    activeFormKey.value = FormDesignKeyEnum.CONTRACT;
    activeSourceId.value = props.sourceId;
    formCreateDrawerVisible.value = true;
  }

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
    formKey: FormDesignKeyEnum.CONTRACT,
  });

  async function handleBeforeChangeStage() {
    return getUpdateReviewExtraParams(Boolean(detailInfo.value?.approved && updateExecute.value));
  }

  const canUpdateStage = computed(() => {
    if (props.readonly || !detailInfo.value) {
      return false;
    }

    return hasApprovalScopedPermission(detailInfo.value, ['CONTRACT:UPDATE']);
  });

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

  function handleDelete(row: ContractItem) {
    openModal({
      type: 'error',
      title: t('common.deleteConfirmTitle', { name: characterLimit(row.name) }),
      content: t('common.deleteConfirmContent'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteContract(row.id);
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

  function handleRevoke() {
    revokeByResourceId(props.sourceId, {
      onSuccess: async () => {
        await initApprovalPermission();
        handleSaved();
      },
    });
  }

  // 回款
  const linkFormInfo = ref();
  const { initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: ref(FormDesignKeyEnum.CONTRACT),
    sourceId: activeSourceId,
  });
  async function handlePaymentRecord(row: ContractItem) {
    activeSourceId.value = row.id;
    initialSourceName.value = row.name;
    needInitDetail.value = false;
    activeFormKey.value = FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD;
    await initFormConfig();
    await initFormDetail(false, true);
    linkFormInfo.value = linkFormFieldMap.value;
    formCreateDrawerVisible.value = true;
  }

  const showQuotationDetailDrawer = ref(false);
  const activeQuotationSourceId = ref('');
  function openQuotationDetail(params: { id: string }) {
    showQuotationDetailDrawer.value = true;
    activeQuotationSourceId.value = params.id;
  }

  function handleEditQuotation(id: string) {
    activeFormKey.value = FormDesignKeyEnum.OPPORTUNITY_QUOTATION;
    activeSourceId.value = id;
    needInitDetail.value = true;
    linkFormInfo.value = undefined;
    formCreateDrawerVisible.value = true;
  }

  const showOptOverviewDrawer = ref<boolean>(false);
  const activeOpportunity = ref();
  function openOpportunityDetail(params: { id: string }) {
    showOptOverviewDrawer.value = true;
    activeOpportunity.value = {
      id: params.id,
    };
  }

  async function handleButtonClick(actionKey: string) {
    switch (actionKey) {
      case 'edit':
        handleEdit();
        break;
      case 'revoke':
        handleRevoke();
        break;
      case 'review':
        handleReview();
        break;
      case 'paymentRecord':
        handlePaymentRecord(detailInfo.value);
        break;
      case 'delete':
        handleDelete(detailInfo.value);
        break;
      default:
        break;
    }
  }

  const formDescriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();

  function handleApprovalFieldsSaved() {
    approvalDetailRefreshKey.value += 1;
    handleSaved();
  }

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

  async function initStageConfig() {
    try {
      stageConfig.value = await getContractStatusConfig();
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function initDetailTabConfig() {
    // TODO: 确认 CONTRACT_SNAPSHOT 是否同步 detailTabs；若同步可移除此处额外的普通表单配置请求。
    try {
      const config = await getContractFormConfig();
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
        initApprovalPermission();
      } else {
        detailInfo.value = {};
      }
    },
    { immediate: true }
  );

  function showBusinessTitleDetail(params: { id: string }) {
    emit('openBusinessTitleDrawer', params);
  }
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.CONTRACT,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'contract',
    refresh: () => formDescriptionRef.value?.refreshFormDescription(),
  });
</script>
