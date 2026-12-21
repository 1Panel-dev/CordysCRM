<template>
  <CrmDrawer
    v-model:show="show"
    :minWidth="600"
    resizable
    no-padding
    :footer="false"
    :title="sourceName"
    :view-size="formViewSize"
  >
    <template #titleLeft>
      <CrmApprovalStatus
        v-if="showApprovalStatus"
        :status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
        hide-if-no-status
      />
    </template>
    <template #title>
      <div class="flex min-w-0 items-center gap-[12px]">
        <n-tooltip trigger="hover" :delay="300">
          <template #trigger>
            <div class="one-line-text min-w-0 max-w-[300px] !leading-[20px]">
              {{ sourceName }}
            </div>
          </template>
          {{ sourceName }}
        </n-tooltip>
        <n-tooltip v-if="collaborators.length" placement="bottom-start" :delay="300">
          <template #trigger>
            <div
              class="flex flex-shrink-0 cursor-pointer items-center -space-x-[8px]"
              @click="activeTab = 'collaborator'"
            >
              <div
                class="relative z-[1] flex h-[32px] w-[32px] items-center justify-center rounded-full border border-[var(--primary-8)] bg-white"
                :style="{ zIndex: displayedCollaborators.length + 1 }"
              >
                <CrmAvatar
                  :avatar="detailInfo.ownerAvatar"
                  :is-user="false"
                  :size="30"
                  :word="detailInfo.ownerName"
                  class="bg-[var(--primary-1)] text-white"
                />
                <span
                  class="absolute -right-[4px] -top-[1px] flex h-[12px] w-[12px] items-center justify-center rounded-full bg-[var(--primary-8)]"
                >
                  <CrmIcon type="iconicon_crown1" :size="10" color="var(--text-n10)" />
                </span>
              </div>
              <div
                v-for="(person, index) in displayedCollaborators"
                :key="person.id"
                class="relative flex h-[32px] w-[32px] items-center justify-center rounded-full border border-white bg-white"
                :style="{ zIndex: displayedCollaborators.length - index }"
              >
                <CrmAvatar
                  :avatar="person.avatar ?? undefined"
                  :is-user="false"
                  :size="30"
                  :word="person.userName"
                  class="bg-[var(--text-n5)] text-white"
                />
              </div>
              <div
                v-if="hiddenCollaboratorCount"
                class="relative flex h-[32px] w-[32px] items-center justify-center rounded-full border border-white bg-white"
                :style="{ zIndex: displayedCollaborators.length + 1 }"
              >
                <n-avatar round :size="30" class="bg-[var(--text-n5)] text-[12px] text-white">
                  +{{ hiddenCollaboratorCount }}
                </n-avatar>
              </div>
            </div>
          </template>
          <div class="max-w-[320px] break-all">{{ collaboratorNames }}</div>
        </n-tooltip>
      </div>
    </template>
    <template #titleRight>
      <CrmOperationButton
        v-if="detailInitialized"
        class="gap-[12px]"
        :group-list="detailActions.groupList"
        :more-list="detailActions.moreList"
        :not-show-divider="true"
        @pop-update="handleTransferPopUpdate"
        @select="handleButtonSelect"
      >
        <template #more>
          <n-button type="primary" ghost class="n-btn-outline-primary">
            {{ t('common.more') }}
            <CrmIcon class="ml-[8px]" type="iconicon_chevron_down" :size="16" />
          </n-button>
        </template>
        <template #transferPopContent>
          <TransferForm
            ref="transferFormRef"
            v-model:form="transferForm"
            :module-type="ModuleConfigEnum.CUSTOMER_MANAGEMENT"
          />
        </template>
      </CrmOperationButton>
    </template>
    <div class="h-full bg-[var(--text-n9)] p-[16px]">
      <CrmCard
        v-show="detailInitialized && showDetailTabs"
        no-content-padding
        hide-footer
        auto-height
        class="mb-[16px]"
      >
        <CrmTab v-model:active-tab="activeTab" no-content :tab-list="displayTabList" type="line">
          <template #suffix>
            <CrmTabSetting
              v-if="availableDetailTabIds !== undefined"
              :tab-list="enabledDetailTabList"
              :setting-key="`${FormDesignKeyEnum.CUSTOMER}-settingKey`"
              @init="initTabList"
            />
          </template>
        </CrmTab>
      </CrmCard>
      <CrmCard contentHeight="100%" hide-footer :special-height="64" no-content-padding>
        <div v-show="activeTab === 'customer'" class="h-full overflow-hidden">
          <CrmApprovalDetail
            v-if="show"
            :comment-mention-id="props.commentMentionId"
            :form-key="FormDesignKeyEnum.CUSTOMER"
            :source-id="props.sourceId"
            :refresh-key="approvalDetailRefreshKey"
            :approval-status="detailInfo?.approvalStatus || ProcessStatusEnum.NONE"
            :readonly="detailReadonly"
            left-loading
            @saveApproval="handleSaveApproval"
            @delete-approved="handleDeleteApproved"
          >
            <template #left="{ fieldPermissions, taskNode, setLoading, setEditing }">
              <ApprovalFieldEditor
                ref="descriptionRef"
                :form-key="FormDesignKeyEnum.CUSTOMER"
                :source-id="props.sourceId"
                :refresh-key="refreshKey"
                :field-permissions="fieldPermissions"
                :task-node="taskNode"
                :approval-task-id="props.approvalTaskId"
                :comment-mention-id="props.commentMentionId"
                :set-loading="setLoading"
                :set-editing="setEditing"
                :readonly="detailReadonly || !hasApprovalScopedPermission(detailInfo, ['CUSTOMER_MANAGEMENT:UPDATE'])"
                @init="handleDescriptionInit"
                @refresh="emit('refresh')"
                @saved="handleSaved"
              />
            </template>
          </CrmApprovalDetail>
        </div>
        <div v-if="activeTab === 'contact'" class="h-full px-[24px] pt-[24px]">
          <!-- 协作权限变化后重新生成列表列配置，避免保留初始化时的操作列。 -->
          <Suspense>
            <ContactTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_CONTACT"
              :refresh-key="refreshKey"
              :source-id="props.sourceId"
              :initial-source-name="sourceName"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              :independent-detail="!props.readonly"
              :form-key="FormDesignKeyEnum.CUSTOMER_CONTACT"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
            />
          </Suspense>
        </div>
        <FollowDetail
          v-if="['followRecord', 'followPlan'].includes(activeTab) && show"
          :active-type="(activeTab as 'followRecord' | 'followPlan')"
          wrapper-class="h-full"
          virtual-scroll-height="calc(100vh - 254px)"
          :follow-api-key="FormDesignKeyEnum.CUSTOMER"
          :source-id="props.sourceId"
          :refresh-key="refreshKey"
          :initial-source-name="sourceName"
          :show-add="
            hasAnyPermission([activeTab === 'followPlan' ? 'FOLLOW_PLAN:ADD' : 'FOLLOW_RECORD:ADD']) &&
            !detailReadonly &&
            !collaborationReadonly
          "
          :readonly="detailReadonly"
          :hide-convert="collaborationReadonly"
          :parentFormKey="FormDesignKeyEnum.CUSTOMER"
        />
        <div v-if="activeTab === 'headRecord'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <CrmHeaderTable
              :form-key="FormDesignKeyEnum.CUSTOMER_OPEN_SEA"
              :source-id="props.sourceId"
              :load-list-api="getCustomerHeaderList"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'relation'" class="h-full px-[24px] pt-[24px]">
          <customerRelation
            :source-id="props.sourceId"
            :readonly="detailReadonly || !hasApprovalScopedPermission(detailInfo, ['CUSTOMER_MANAGEMENT:UPDATE'])"
          />
        </div>
        <div v-if="activeTab === 'opportunityInfo'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <opportunityTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_OPPORTUNITY"
              :source-id="props.sourceId"
              :customer-name="sourceName"
              is-customer-tab
              :form-key="FormDesignKeyEnum.CUSTOMER_OPPORTUNITY"
              :readonly="detailReadonly"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
              :hide-create="collaborationReadonly"
              hideBoard
              @open-customer-drawer="handleOpenRelatedCustomerDrawer"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'collaborator'" class="h-full px-[24px] pt-[24px]">
          <collaborator
            :source-id="props.sourceId"
            :owner-id="detailInfo.owner"
            :collaborators="collaborators"
            :readonly="detailReadonly || !hasApprovalScopedPermission(detailInfo, ['CUSTOMER_MANAGEMENT:UPDATE'])"
            @refresh="initCollaborators"
          />
        </div>
        <div v-if="activeTab === 'contract'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <ContractTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_CONTRACT"
              :customer-id="props.sourceId"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
              :detail-tab-query="contractTabStatisticQuery"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              disable-customer-link
              hide-board
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'contractPayment'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <PaymentTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_PAYMENT_PLAN"
              :form-key="FormDesignKeyEnum.CONTRACT_PAYMENT"
              :customer-id="props.sourceId"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              :independent-detail="!props.readonly"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
              @open-contract-drawer="handleOpenContractDrawer"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'contractPaymentRecord'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <PaymentRecordTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_PAYMENT_RECORD"
              :form-key="FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD"
              :customer-id="props.sourceId"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              :independent-detail="!props.readonly"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
              @open-contract-drawer="handleOpenContractDrawer"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'invoice'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <InvoiceTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_INVOICE"
              :customer-id="props.sourceId"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              :independent-detail="!props.readonly"
              :parent-resource-id="props.sourceId"
              :parent-form-id="FormDesignKeyEnum.CUSTOMER"
              @open-contract-drawer="handleOpenContractDrawer"
              @open-business-title-drawer="handleOpenBusinessTitleDrawer"
              @open-customer-drawer="handleOpenRelatedCustomerDrawer"
            />
          </Suspense>
        </div>
        <div v-if="activeTab === 'order'" class="h-full px-[24px] pt-[24px]">
          <Suspense>
            <OrderTable
              :key="String(detailReadonly)"
              :table-key="TableKeyEnum.CUSTOMER_DETAIL_ORDER"
              :formKey="FormDesignKeyEnum.CUSTOMER_ORDER"
              :sourceId="props.sourceId"
              isCustomerTab
              :detail-tab-query="orderTabStatisticQuery"
              :detail-tab-statistic-form-key="FormDesignKeyEnum.CUSTOMER"
              :detail-tab-statistic-query="orderTabStatisticQuery"
              :detail-tab-resource-id="props.sourceId"
              :detail-tab-page-form-id="FormDesignKeyEnum.CUSTOMER"
              :readonly="detailReadonly"
              :hide-create="collaborationReadonly"
              :independent-detail="!props.readonly"
              @open-contract-drawer="handleOpenContractDrawer"
            />
          </Suspense>
        </div>
        <CrmChangeRecord
          v-if="activeTab === 'changeRecord'"
          v-model:keyword="changeKeyword"
          v-model:operator="changeOperator"
          :source-id="props.sourceId"
          :approval-task-id="props.approvalTaskId"
          :approval-instance-id="props.approvalInstanceId"
          :comment-mention-id="props.commentMentionId"
          :fetcher="(params) => getChangeLogList(FormDesignKeyEnum.CUSTOMER, params)"
        />
        <template v-for="item in customDetailTabTableList" :key="String(item.tab.name)">
          <div v-if="activeTab === item.tab.name" class="h-full px-[24px] pt-[24px]">
            <Suspense>
              <component
                :is="item.table.component"
                :key="String(detailReadonly)"
                v-bind="item.table.props"
                :readonly="detailReadonly"
                :hide-create="collaborationReadonly"
                hideBoard
              />
            </Suspense>
          </div>
        </template>
      </CrmCard>
      <CrmMoveModal
        v-model:show="showMoveModal"
        :reason-key="ReasonTypeEnum.CUSTOMER_POOL_RS"
        :source-id="props.sourceId"
        :name="sourceName"
        type="warning"
        @refresh="handleRemoveSuccess"
      />
      <ContractDetailDrawer
        v-model:visible="showContractDetailDrawer"
        :sourceId="activeSourceId"
        @showCustomerDrawer="handleOpenCustomerDrawer"
      />
      <businessTitleDrawer v-model:visible="showBusinessTitleDetailDrawer" :source-id="activeBusinessTitleSourceId" />
      <CustomerOverviewDrawer
        v-if="showRelatedCustomerDrawer"
        v-model:show="showRelatedCustomerDrawer"
        :source-id="relatedCustomerId"
      />
    </div>
    <CrmFormCreateDrawer
      v-model:visible="formCreateDrawerVisible"
      :form-key="FormDesignKeyEnum.CUSTOMER"
      :source-id="props.sourceId"
      need-init-detail
      @saved="handleSaved"
      @review="handleFormReview"
    />
  </CrmDrawer>
</template>

<script setup lang="ts">
  import { NAvatar, NButton, NTooltip, useMessage } from 'naive-ui';

  import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { ModuleConfigEnum, ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';
  import { ProcessStatusEnum } from '@lib/shared/enums/process';
  import { TableKeyEnum } from '@lib/shared/enums/tableEnum';
  import { useChangeRecordFilters } from '@lib/shared/hooks/useChangeRecords';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { CollaborationItem, CollaborationType } from '@lib/shared/models/customer';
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
  import CrmAvatar from '@/components/business/crm-avatar/index.vue';
  import CrmChangeRecord from '@/components/business/crm-change-record/index.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import ContactTable from '@/components/business/crm-form-create-table/contactTable.vue';
  import CrmHeaderTable from '@/components/business/crm-header-table/index.vue';
  import CrmMoveModal from '@/components/business/crm-move-modal/index.vue';
  import CrmOperationButton from '@/components/business/crm-operation-button/index.vue';
  import CrmTabSetting from '@/components/business/crm-tab-setting/index.vue';
  import type { TabContentItem } from '@/components/business/crm-tab-setting/type';
  import TransferForm from '@/components/business/crm-transfer-modal/transferForm.vue';
  import collaborator from './collaborator.vue';
  import customerRelation from './customerRelation.vue';
  import businessTitleDrawer from '@/views/contract/businessTitle/components/detail.vue';
  import ContractTable from '@/views/contract/contract/components/contractTable.vue';
  import ContractDetailDrawer from '@/views/contract/contract/components/detail.vue';
  import PaymentTable from '@/views/contract/contractPaymentPlan/components/paymentTable.vue';
  import PaymentRecordTable from '@/views/contract/contractPaymentRecord/components/paymentTable.vue';
  import InvoiceTable from '@/views/contract/invoice/components/invoiceTable.vue';
  import opportunityTable from '@/views/opportunity/components/opportunityTable.vue';
  import OrderTable from '@/views/order/order/components/orderTable.vue';

  import {
    deleteCustomer,
    getChangeLogList,
    getCustomerCollaborationList,
    getCustomerHeaderList,
    transferCustomer,
  } from '@/api/modules';
  import useApprovalOperation from '@/hooks/useApprovalOperation';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormDetailTabAvailability from '@/hooks/useFormDetailTabAvailability';
  import useFormDetailTabs from '@/hooks/useFormDetailTabs';
  import useFormDetailTabTable from '@/hooks/useFormDetailTabTable';
  import useModal from '@/hooks/useModal';
  import { useRelatedDetailRefresh } from '@/hooks/useRelatedDataRefresh';
  import useUpdateReviewChange from '@/hooks/useUpdateReviewChange';
  import useUserStore from '@/store/modules/user';
  import { hasAnyPermission } from '@/utils/permission';

  defineOptions({
    name: 'CustomerOverviewDrawer',
  });

  const FollowDetail = defineAsyncComponent(() => import('@/components/business/crm-follow-detail/index.vue'));

  const props = defineProps<{
    sourceId: string;
    readonly?: boolean;
    approvalTaskId?: string;
    approvalInstanceId?: string;
    commentMentionId?: string;
  }>();
  const emit = defineEmits<{
    (e: 'approvalSuccess'): void;
    (e: 'saved'): void;
    (e: 'deleted'): void;
    (e: 'deleteApproved'): void;
    (e: 'transfer'): void;
    (e: 'refresh'): void;
  }>();

  const { t } = useI18n();
  const Message = useMessage();
  const userStore = useUserStore();
  const { openModal } = useModal();
  const { getUpdateReviewExtraParams } = useUpdateReviewChange();

  const show = defineModel<boolean>('show', {
    required: true,
  });
  const { keyword: changeKeyword, operator: changeOperator } = useChangeRecordFilters([show, () => props.sourceId]);

  const refreshKey = ref(0);
  const approvalDetailRefreshKey = ref(0);
  const formConfig = ref<FormConfig>();
  const detailInfo = ref<Record<string, any>>({});
  // 协作权限随详情异步返回；加载完成前不渲染操作，避免只读协作人短暂看到可操作按钮。
  const detailInitialized = ref(false);
  const transferLoading = ref(false);
  const collaborationType = ref<CollaborationType>();
  const collaborators = ref<CollaborationItem[]>([]);
  const displayedCollaborators = computed(() => collaborators.value.slice(0, 5));
  const hiddenCollaboratorCount = computed(() => collaborators.value.length - displayedCollaborators.value.length);
  const collaboratorNames = computed(() =>
    [detailInfo.value.ownerName, ...collaborators.value.map((item) => item.userName)].filter(Boolean).join('、')
  );

  // 保留审批等外部只读场景对详情内容的完整只读语义
  const detailReadonly = computed(() => !!props.readonly);

  // 协作“全部只读”仅限制客户顶部操作和各详情标签的新建、导入
  const collaborationReadonly = computed(
    () =>
      collaborationType.value === 'READ_ONLY' ||
      collaborators.value.some(
        (member) => member.userId === userStore.userInfo.id && member.collaborationType === 'READ_ONLY'
      )
  );

  const sourceName = ref('');
  const descriptionRef = ref<InstanceType<typeof ApprovalFieldEditor>>();
  const customerDataActionMap = computed<Record<string, ActionsItem>>(() => ({
    edit: {
      label: t('common.edit'),
      key: 'edit',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CUSTOMER_MANAGEMENT:UPDATE'],
    },
    transfer: {
      label: t('common.transfer'),
      key: 'transfer',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CUSTOMER_MANAGEMENT:TRANSFER'],
      popConfirmProps: {
        loading: transferLoading.value,
        title: t('common.transfer'),
        positiveText: t('common.confirm'),
        iconType: 'primary' as const,
      },
      popSlotContent: 'transferPopContent',
    },
    moveToOpenSea: {
      label: t('customer.moveToOpenSea'),
      key: 'moveToOpenSea',
      text: false,
      ghost: true,
      class: 'n-btn-outline-primary',
      permission: ['CUSTOMER_MANAGEMENT:RECYCLE'],
    },
    delete: {
      label: t('common.delete'),
      key: 'delete',
      text: false,
      ghost: true,
      danger: true,
      class: 'n-btn-outline-primary',
      permission: ['CUSTOMER_MANAGEMENT:DELETE'],
    },
  }));

  const {
    initApprovalPermission,
    resolveRowOperation,
    showApprovalStatus,
    updateExecute,
    deleteExecute,
    approvalPermissionReady,
    hasApprovalScopedPermission,
  } = useApprovalOperation<Record<string, any>>({
    formType: FormDesignKeyEnum.CUSTOMER,
    dataActionMap: () => customerDataActionMap.value,
    isDetail: true,
    forceMoreActionKeys: ['transfer'],
  });

  const { reviewByFormResult, reviewByResourceId, revokeByResourceId } = useApprovalResourceAction({
    formKey: FormDesignKeyEnum.CUSTOMER,
  });

  const detailActions = computed<{
    groupList: ActionsItem[];
    moreList: ActionsItem[];
  }>(() => {
    if (detailReadonly.value) {
      return {
        groupList: [],
        moreList: [],
      };
    }

    const detailAction = resolveRowOperation(detailInfo.value);

    return {
      moreList: detailAction.moreList,
      groupList: detailAction.groupList.map((e) => ({
        ...e,
        text: false,
        ghost: true,
        class: 'n-btn-outline-primary',
      })),
    };
  });

  const activeTab = ref('customer');
  const staticTabList = computed<TabContentItem[]>(() => {
    const fullList = [
      {
        name: 'followRecord',
        tab: t('crmFollowRecord.followRecord'),
        enable: true,
        permission: ['FOLLOW_RECORD:READ'],
        internalKey: 'CUSTOMER_FOLLOW_RECORD',
      },
      {
        name: 'contact',
        tab: t('opportunity.contactInfo'),
        enable: true,
        permission: ['CUSTOMER_MANAGEMENT_CONTACT:READ'],
        internalKey: 'CUSTOMER_CONTACT',
      },
      {
        name: 'followPlan',
        tab: t('common.plan'),
        enable: true,
        permission: ['FOLLOW_PLAN:READ'],
        internalKey: 'CUSTOMER_FOLLOW_PLAN',
      },
      {
        name: 'headRecord',
        tab: t('common.headRecord'),
        enable: true,
        internalKey: 'CUSTOMER_OWNER_RECORD',
      },
      {
        name: 'relation',
        tab: t('customer.relation'),
        enable: true,
        internalKey: 'CUSTOMER_RELATION',
      },
      {
        name: 'opportunityInfo',
        tab: t('customer.opportunityInfo'),
        enable: true,
        permission: ['OPPORTUNITY_MANAGEMENT:READ'],
        internalKey: 'CUSTOMER_OPPORTUNITY',
      },
      {
        name: 'collaborator',
        tab: t('customer.collaborator'),
        enable: true,
        internalKey: 'CUSTOMER_COLLABORATION',
      },
      {
        name: 'contract',
        tab: t('module.contract'),
        enable: true,
        permission: ['CONTRACT:READ'],
        internalKey: 'CUSTOMER_CONTRACT',
      },
      {
        name: 'contractPayment',
        tab: t('module.paymentPlan'),
        enable: true,
        permission: ['CONTRACT_PAYMENT_PLAN:READ'],
        internalKey: 'CUSTOMER_PAYMENT_PLAN',
      },
      {
        name: 'contractPaymentRecord',
        tab: t('module.paymentRecord'),
        enable: true,
        permission: ['CONTRACT_PAYMENT_RECORD:READ'],
        internalKey: 'CUSTOMER_PAYMENT_RECORD',
      },
      {
        name: 'invoice',
        tab: t('module.invoice'),
        enable: true,
        permission: ['CONTRACT_INVOICE:READ'],
        internalKey: 'CUSTOMER_INVOICE',
      },
      {
        name: 'order',
        tab: t('module.order'),
        enable: true,
        permission: ['ORDER:READ'],
        internalKey: 'CUSTOMER_ORDER',
      },
      { name: 'changeRecord', tab: t('common.changeRecord'), enable: true, internalKey: 'CHANGE_LOG' },
    ];
    return fullList;
  });
  const { availableDetailTabIds } = useFormDetailTabAvailability(formConfig, FormDesignKeyEnum.CUSTOMER);
  const { customDetailTabList, enabledDetailTabList } = useFormDetailTabs(
    formConfig,
    staticTabList,
    availableDetailTabIds,
    { name: 'customer', tab: t('crmFormDesign.customer'), enable: true }
  );
  const showDetailTabs = computed(() => enabledDetailTabList.value.length > 1);
  const { getDetailTabTable } = useFormDetailTabTable();
  // 内置合同和订单标签的详情分页、统计使用已保存表单配置中的关联字段。
  const contractTabStatisticQuery = computed(() => {
    const tab = formConfig.value?.detailTabs?.find((item) => item.internalKey === 'CUSTOMER_CONTRACT');
    if (!tab?.relatedForm?.id || !tab.relatedField?.id) return undefined;
    return { relatedFormId: tab.relatedForm.id, relatedFieldId: tab.relatedField.id };
  });
  const orderTabStatisticQuery = computed(() => {
    const tab = formConfig.value?.detailTabs?.find((item) => item.internalKey === 'CUSTOMER_ORDER');
    if (!tab?.relatedForm?.id || !tab.relatedField?.id) return undefined;
    return { relatedFormId: tab.relatedForm.id, relatedFieldId: tab.relatedField.id };
  });
  const customDetailTabTableList = computed(() =>
    customDetailTabList.value.flatMap((tab) => {
      const table = getDetailTabTable(tab.detailTab, props.sourceId, FormDesignKeyEnum.CUSTOMER);
      if (
        table &&
        [
          FormDesignKeyEnum.CONTACT,
          FormDesignKeyEnum.CONTRACT_PAYMENT,
          FormDesignKeyEnum.CONTRACT_PAYMENT_RECORD,
          FormDesignKeyEnum.INVOICE,
          FormDesignKeyEnum.ORDER,
          FormDesignKeyEnum.FOLLOW_RECORD,
          FormDesignKeyEnum.FOLLOW_PLAN,
          FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
          FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
        ].includes(tab.detailTab?.relatedForm?.id as FormDesignKeyEnum)
      ) {
        table.props.independentDetail = !props.readonly;
      }
      return table ? [{ tab, table }] : [];
    })
  );
  const settingTabList = ref<TabContentItem[]>([]);
  const displayTabList = computed(() =>
    settingTabList.value.length ? settingTabList.value : enabledDetailTabList.value
  );

  function initTabList(list: TabContentItem[]) {
    settingTabList.value = list;
    // 仅在完整标签配置就绪后校验，避免加载中间态将上次活动标签重置为“客户”。
    if (detailInitialized.value && !list.some((item) => item.name === activeTab.value)) {
      activeTab.value = list[0]?.name as string;
    }
  }

  const formCreateDrawerVisible = ref(false);
  const transferForm = ref<any>({
    owner: null,
    belongToPublicPool: null,
  });

  function resetTransferForm() {
    transferForm.value = {
      owner: null,
      belongToPublicPool: null,
    };
  }

  function handleTransferPopUpdate(key: string, visible: boolean) {
    if (key === 'transfer' && visible) {
      resetTransferForm();
    }
  }

  // 转移
  async function transfer() {
    try {
      const extraParams = await getUpdateReviewExtraParams(Boolean(detailInfo.value?.approved && updateExecute.value));
      if (extraParams === false) {
        return;
      }

      transferLoading.value = true;
      await transferCustomer({
        id: props.sourceId,
        owner: transferForm.value.owner,
        ...extraParams,
      });
      Message.success(t('common.transferSuccess'));
      resetTransferForm();
      descriptionRef.value?.initFormDescription();
      emit('transfer');
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    } finally {
      transferLoading.value = false;
    }
  }

  // 删除
  function handleDelete() {
    openModal({
      type: 'error',
      title: t('customer.deleteTitleTip'),
      content: t('customer.batchDeleteContentTip'),
      positiveText: deleteExecute.value ? t('crm.approval.confirmAndSubmitReview') : t('common.confirmDelete'),
      negativeText: t('common.cancel'),
      onPositiveClick: async () => {
        try {
          await deleteCustomer(props.sourceId);
          Message.success(deleteExecute.value ? t('common.reviewSuccess') : t('common.deleteSuccess'));
          if (!deleteExecute.value) {
            emit('approvalSuccess');
          }
          emit('deleted');
          show.value = false;
        } catch (error) {
          // eslint-disable-next-line no-console
          console.error(error);
        }
      },
    });
  }

  // 移入公海
  const showMoveModal = ref(false);
  function handleMoveToPublicPool() {
    showMoveModal.value = true;
  }

  function handleSaved(_res?: any, isUpdateReview?: boolean) {
    if (isUpdateReview) {
      approvalDetailRefreshKey.value += 1;
    }
    refreshKey.value += 1;
    emit('saved');
  }

  function handleFormReview(res: any) {
    reviewByFormResult(res, {
      onSuccess: handleSaved,
    });
  }

  function handleReview() {
    reviewByResourceId(props.sourceId, {
      onSuccess: handleSaved,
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

  async function handleSaveApproval(callback: () => Promise<any>, _hasFieldPermission: boolean) {
    await callback();
    emit('approvalSuccess');
    handleSaved();
  }

  function handleDeleteApproved() {
    show.value = false;
    emit('deleteApproved');
  }

  function handleButtonSelect(key: string) {
    if (key === 'edit') {
      formCreateDrawerVisible.value = true;
    } else if (key === 'review') {
      handleReview();
    } else if (key === 'revoke') {
      handleRevoke();
    } else if (key === 'delete') {
      handleDelete();
    } else if (key === 'pop-transfer') {
      transfer();
    } else if (key === 'moveToOpenSea') {
      handleMoveToPublicPool();
    }
  }

  const formViewSize = ref<FormViewSize>('large');
  const setAiRecord = useAiDetailContext(
    'customer',
    show,
    () => props.sourceId,
    () => approvalPermissionReady.value && hasApprovalScopedPermission(detailInfo.value, ['CUSTOMER_MANAGEMENT:READ'])
  );
  function handleDescriptionInit(
    _collaborationType?: CollaborationType,
    _sourceName?: string,
    detail?: Record<string, any>,
    config?: FormConfig
  ) {
    detailInitialized.value = true;
    collaborationType.value = _collaborationType;
    sourceName.value = _sourceName || '';
    detailInfo.value = detail ?? {};
    setAiRecord(detail);
    formConfig.value = config;
    formViewSize.value = config?.viewSize || 'large';
  }

  const showContractDetailDrawer = ref(false);
  const activeSourceId = ref<string>('');
  function handleOpenContractDrawer(params: { id: string }) {
    activeSourceId.value = params.id;
    showContractDetailDrawer.value = true;
  }

  const showBusinessTitleDetailDrawer = ref(false);
  const activeBusinessTitleSourceId = ref<string>('');
  function handleOpenBusinessTitleDrawer(params: { id: string }) {
    activeBusinessTitleSourceId.value = params.id;
    showBusinessTitleDetailDrawer.value = true;
  }

  const showRelatedCustomerDrawer = ref(false);
  const relatedCustomerId = ref('');
  function handleOpenRelatedCustomerDrawer(params: { customerId: string }) {
    if (!params.customerId || params.customerId === props.sourceId) {
      return;
    }
    relatedCustomerId.value = params.customerId;
    showRelatedCustomerDrawer.value = true;
  }

  function handleRemoveSuccess() {
    show.value = false;
    // 移入公海可能移除最后一条审批中数据；通知列表重新获取审批配置以更新状态列显隐。
    emit('approvalSuccess');
    emit('deleted');
  }

  function handleOpenCustomerDrawer(params: { customerId: string }) {
    if (params.customerId === props.sourceId) {
      showContractDetailDrawer.value = false;
      return;
    }
    handleOpenRelatedCustomerDrawer(params);
  }

  async function initCollaborators() {
    const { sourceId } = props;
    if (!show.value || !sourceId) {
      collaborators.value = [];
      return;
    }

    try {
      const list = await getCustomerCollaborationList({ customerId: sourceId });
      if (show.value && props.sourceId === sourceId) collaborators.value = list;
    } catch {
      if (props.sourceId === sourceId) collaborators.value = [];
    }
  }

  watch(
    [() => show.value, () => props.sourceId],
    ([visible, sourceId]) => {
      detailInitialized.value = false;
      if (!visible) {
        detailInfo.value = {};
        collaborationType.value = undefined;
        collaborators.value = [];
      } else if (sourceId) {
        initApprovalPermission();
        initCollaborators();
      } else {
        collaborators.value = [];
      }
    },
    { immediate: true }
  );
  useRelatedDetailRefresh({
    formId: () => FormDesignKeyEnum.CUSTOMER,
    resourceId: () => props.sourceId || '',
    active: () => activeTab.value === 'customer',
    refresh: () => descriptionRef.value?.refreshFormDescription(),
  });
</script>

<style lang="less" scoped></style>
