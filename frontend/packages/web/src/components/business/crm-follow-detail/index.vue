<template>
  <div :class="`crm-follow-detail p-[24px] ${props.wrapperClass}`">
    <div class="mb-[16px] flex items-center justify-between gap-[16px]">
      <div v-if="showAdd && canAdd">
        <n-button type="primary" @click="handleAdd">
          {{ t(props.activeType === 'followPlan' ? 'crmFollowRecord.writePlan' : 'crmFollowRecord.writeRecord') }}
        </n-button>
      </div>
      <div class="flex flex-1 justify-between gap-[12px]">
        <CrmTab
          v-if="props.activeType === 'followPlan'"
          v-model:active-tab="activeStatus"
          no-content
          :tab-list="statusTabList"
          type="segment"
          @change="() => loadFollowList(true)"
        >
        </CrmTab>
        <CrmSearchInput
          v-model:value="followKeyword"
          :placeholder="t('common.byKeywordSearch')"
          class="mr-[1px] !w-[240px]"
          @search="(val) => searchData(val)"
        />
      </div>
    </div>
    <n-spin :show="loading" class="h-[calc(100%-48px)] overflow-hidden" content-class="h-full">
      <FollowRecord
        :key="props.activeType"
        v-model:data="data"
        :virtual-scroll-height="`${props.virtualScrollHeight || '1000px'}`"
        :get-description-fun="getDescriptionFun"
        key-field="id"
        :disabled-open-detail="props.followApiKey !== 'myPlan'"
        :type="props.activeType"
        :empty-text="emptyText"
        :get-disabled-fun="(item) => canEdit && getShowAction(item)"
        :readonly="props.readonly"
        @reach-bottom="handleReachBottom"
        @change="changePlanStatus"
      >
        <template #headerAction="{ item }">
          <div v-if="getShowAction(item)" class="flex items-center gap-[12px]">
            <n-button type="primary" class="text-btn-primary" quaternary @click="handleDetail(item)">
              {{ t('common.detail') }}
            </n-button>
            <n-button v-if="canEdit" type="primary" class="text-btn-primary" quaternary @click="handleEdit(item)">
              {{ t('common.edit') }}
            </n-button>
            <n-button
              v-if="canConvert && [CustomerFollowPlanStatusEnum.COMPLETED].includes(item.status) && !item.converted"
              type="primary"
              class="text-btn-primary"
              quaternary
              @click="handleConvert(item)"
            >
              {{ t('common.convertPlanToRecord') }}
            </n-button>
            <n-button v-if="canDelete" type="error" class="text-btn-error" quaternary @click="handleDelete(item)">
              {{ t('common.delete') }}
            </n-button>
          </div>
        </template>
        <template #createTime="{ descItem }">
          <div class="flex items-center gap-[8px]">
            {{ dayjs(descItem.value).format('YYYY-MM-DD HH:mm:ss') }}
          </div>
        </template>
        <template #updateTime="{ descItem }">
          <div class="flex items-center gap-[8px]">
            {{ dayjs(descItem.value).format('YYYY-MM-DD HH:mm:ss') }}
          </div>
        </template>
      </FollowRecord>
    </n-spin>
    <CrmFormCreateDrawer
      v-model:visible="formDrawerVisible"
      :form-key="realFormKey"
      :source-id="realFollowSourceId"
      :initial-source-name="props.initialSourceName"
      :need-init-detail="needInitDetail"
      :link-form-info="linkFormFieldMap"
      :link-form-key="linkFormKey"
      :link-scenario="linkScenario"
      :other-save-params="otherSaveParams"
      @saved="handleAfterSave"
    />

    <DetailDrawer
      v-model:show="showDetailDrawer"
      :form-key="detailFormKey"
      :source-id="sourceId"
      :source-name="sourceName"
      :refresh-key="refreshDetailKey"
      :readonly="props.readonly"
      :hide-convert="props.hideConvert"
      :detail="activeItem"
      @delete="handleDelete(activeItem as FollowDetailItem)"
      @edit="handleEdit(activeItem as FollowDetailItem)"
      @convert="(activeItem)=>handleConvert(activeItem as FollowDetailItem)"
      @detail-init="handleDetailInit"
      @count-change="handleCommentCountChange"
      @status-change="handleStatusChange"
    />
  </div>
</template>

<script lang="ts" setup>
  import { NButton, NSpin } from 'naive-ui';
  import dayjs from 'dayjs';

  import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
  import { FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { CustomerFollowPlanListItem, FollowDetailItem, StatusTagKey } from '@lib/shared/models/customer';

  import type { Description } from '@/components/pure/crm-detail-card/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import DetailDrawer from '@/components/business/crm-follow-drawer/components/detailDrawer.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import FollowRecord from './followRecord.vue';

  import { useTabDetail } from '@/hooks/useDataSourceDetail';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import { notifyRelatedDataChanged, useRelatedDataListener } from '@/hooks/useRelatedDataRefresh';
  import { hasAnyPermission } from '@/utils/permission';

  import { descriptionList, statusTabList } from './config';
  import useFollowApi, { type followEnumType } from './useFollowApi';

  const { t } = useI18n();

  export type ActiveType = 'followPlan' | 'followRecord';

  interface FollowDetailProps {
    activeType: 'followRecord' | 'followPlan'; // 跟进记录|跟进计划
    followApiKey: followEnumType; // 跟进计划apiKey
    virtualScrollHeight?: string; // 虚拟高度
    wrapperClass?: string;
    sourceId: string; // 资源id
    refreshKey?: number;
    showAction?: boolean; // 显示操作
    readonly?: boolean;
    hideConvert?: boolean;
    initialSourceName?: string; // 初始化详情时的名称
    showAdd?: boolean; // 显示增加按钮
    anyPermission?: string[]; // 无任一权限展示无权限
    parentFormKey?: FormDesignKeyEnum; // 上级表单key
  }

  const props = withDefaults(defineProps<FollowDetailProps>(), {
    showAction: true,
  });
  const permissionPrefix = computed(() => (props.activeType === 'followPlan' ? 'FOLLOW_PLAN' : 'FOLLOW_RECORD'));
  const canAdd = computed(() => !props.readonly && hasAnyPermission([`${permissionPrefix.value}:ADD`]));
  const canEdit = computed(() => !props.readonly && hasAnyPermission([`${permissionPrefix.value}:UPDATE`]));
  const canDelete = computed(() => !props.readonly && hasAnyPermission([`${permissionPrefix.value}:DELETE`]));
  const canConvert = computed(
    () =>
      !props.hideConvert &&
      props.activeType === 'followPlan' &&
      canEdit.value &&
      hasAnyPermission(['FOLLOW_RECORD:ADD'])
  );

  const realFormKey = ref<FormDesignKeyEnum>(FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS);
  const detailFormKey = computed(() =>
    props.activeType === 'followPlan' ? FormDesignKeyEnum.FOLLOW_PLAN : FormDesignKeyEnum.FOLLOW_RECORD
  );
  const refreshDetailKey = ref(0);

  const sourceId = ref('');
  const sourceName = ref('');
  const showDetailDrawer = ref(false);
  const returnToDetail = useTabDetail(detailFormKey, showDetailDrawer, () => sourceId.value);
  const activeItem = ref<FollowDetailItem>();
  function notifyParentDataChanged() {
    if (props.parentFormKey && props.sourceId) {
      notifyRelatedDataChanged(props.parentFormKey, props.sourceId);
    }
  }
  function handleDetail(row: FollowDetailItem) {
    if (returnToDetail(row.id)) return;
    sourceId.value = row.id;
    realFormKey.value =
      props.activeType === 'followRecord' ? FormDesignKeyEnum.FOLLOW_RECORD : FormDesignKeyEnum.FOLLOW_PLAN;
    sourceName.value = row.type === 'CLUE' && row.clueId?.length ? row.clueName : row.customerName;
    activeItem.value = row;
    showDetailDrawer.value = true;
  }

  const formDrawerVisible = ref(false);

  const {
    data,
    loading,
    handleReachBottom,
    searchData,
    activeStatus,
    loadFollowList,
    changePlanStatus,
    followKeyword,
    followFormKeyMap,
    handleDelete,
    getApiKey,
  } = useFollowApi({
    type: toRef(props, 'activeType'),
    followApiKey: props.followApiKey,
    sourceId: toRef(props, 'sourceId'),
    onDeleteSuccess: () => {
      notifyParentDataChanged();
      // 确认删除成功后关闭详情弹窗
      if (showDetailDrawer.value) {
        showDetailDrawer.value = false;
      }
    },
  });

  useRelatedDataListener((formId) => {
    if (formId !== detailFormKey.value) return;
    loadFollowList(true);
    if (showDetailDrawer.value) refreshDetailKey.value += 1;
  });

  function handleDetailInit(detail?: Record<string, any>) {
    if (
      activeItem.value &&
      'converted' in activeItem.value &&
      typeof detail?.converted === 'boolean' &&
      detail.id === activeItem.value.id
    ) {
      activeItem.value.status = detail.status;
      activeItem.value.converted = detail.converted;
    }
    const commentCount = detail?.commentCount;
    if (!activeItem.value || typeof commentCount !== 'number') {
      return;
    }

    activeItem.value.commentCount = commentCount;
    const currentItem = data.value.find((item) => item.id === activeItem.value?.id);
    if (currentItem) {
      currentItem.commentCount = commentCount;
    }
  }

  function handleCommentCountChange(commentCount: number) {
    if (!activeItem.value) {
      return;
    }

    activeItem.value.commentCount = commentCount;
    const currentItem = data.value.find((item) => item.id === activeItem.value?.id);
    if (currentItem) {
      currentItem.commentCount = commentCount;
    }
  }

  function handleStatusChange(status: StatusTagKey) {
    if (activeItem.value) {
      changePlanStatus(activeItem.value, status);
    }
  }

  const needInitDetail = ref(false);
  const otherSaveParams = ref<{ converted?: boolean; sourcePlanId?: string }>({});

  const linkFormKey = ref(FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS);
  const linkScenario = computed(() => {
    if (otherSaveParams.value.sourcePlanId) return FormLinkScenarioEnum.PLAN_TO_RECORD;
    if (props.parentFormKey === FormDesignKeyEnum.CUSTOMER) return FormLinkScenarioEnum.CUSTOMER_TO_RECORD;
    if (props.parentFormKey === FormDesignKeyEnum.BUSINESS) return FormLinkScenarioEnum.OPPORTUNITY_TO_RECORD;
    if (props.parentFormKey === FormDesignKeyEnum.LEAD) return FormLinkScenarioEnum.LEAD_TO_RECORD;
    return FormLinkScenarioEnum.PLAN_TO_RECORD;
  });
  const linkSourceId = computed(() => {
    if (linkScenario.value !== FormLinkScenarioEnum.PLAN_TO_RECORD) {
      return props.sourceId;
    }
    return otherSaveParams.value.sourcePlanId;
  });

  const { fieldList, initFormDetail, initFormConfig, linkFormFieldMap } = useFormCreateApi({
    formKey: computed(() => linkFormKey.value),
    sourceId: linkSourceId,
  });
  const followRecordDescriptionLabelMap = ref<Record<string, string>>({});

  // 避免 handleAdd 重载关联表单配置后污染列表标签。
  function cacheFollowRecordDescriptionLabels() {
    followRecordDescriptionLabelMap.value = descriptionList.reduce<Record<string, string>>(
      (labels, descriptionItem) => {
        if (!descriptionItem.formConfigField) {
          return labels;
        }
        const name = fieldList.value.find((field) => field.businessKey === descriptionItem.formConfigField)?.name;
        if (name) {
          labels[descriptionItem.formConfigField] = name;
        }
        return labels;
      },
      {}
    );
  }

  async function initDescriptionFieldConfig() {
    linkFormKey.value =
      props.activeType === 'followRecord' ? FormDesignKeyEnum.FOLLOW_RECORD : FormDesignKeyEnum.FOLLOW_PLAN;
    await initFormConfig();
    if (props.activeType === 'followRecord') {
      cacheFollowRecordDescriptionLabels();
    }
  }

  watch(
    () => props.activeType,
    // 两个跟进 Tab 切换时组件不会销毁，需重新加载当前 Tab 的字段配置。
    () => initDescriptionFieldConfig(),
    { immediate: true }
  );

  function getDescriptionFun(item: FollowDetailItem) {
    const isLead = item.type === 'CLUE' && item.clueId?.length;
    const customerNameKey = isLead ? 'clueName' : 'customerName';
    let lastDescriptionList = [
      ...(props.followApiKey === 'myPlan' || props.activeType === 'followPlan'
        ? [
            {
              key: customerNameKey,
              label: isLead ? t('crmFollowRecord.companyName') : t('opportunity.customerName'),
              value: customerNameKey,
            },
          ]
        : []),
      ...descriptionList.map((descriptionItem) => {
        if (!descriptionItem.formConfigField) {
          return descriptionItem;
        }
        const label =
          props.activeType === 'followRecord'
            ? followRecordDescriptionLabelMap.value[descriptionItem.formConfigField]
            : fieldList.value.find((field) => field.businessKey === descriptionItem.formConfigField)?.name;
        return {
          ...descriptionItem,
          label,
        };
      }),
    ];

    if (isLead) {
      lastDescriptionList = lastDescriptionList.filter((e) => !['contactName', 'phone'].includes(e.key));
    }

    return (lastDescriptionList.map((desc) => ({
      ...desc,
      value: item[desc.key as keyof FollowDetailItem],
    })) || []) as Description[];
  }

  // 编辑记录或计划
  const realFollowSourceId = ref<string | undefined>('');
  async function handleAdd() {
    otherSaveParams.value = props.activeType === 'followPlan' ? { converted: false } : {};
    realFormKey.value =
      (followFormKeyMap[props.followApiKey as keyof typeof followFormKeyMap]?.[
        props.activeType
      ] as FormDesignKeyEnum) ?? realFormKey.value;
    realFollowSourceId.value = props.sourceId;
    needInitDetail.value = false;
    if (props.activeType === 'followRecord') {
      linkFormKey.value = props.parentFormKey || linkFormKey.value;
      await initFormConfig();
      await initFormDetail(false, true);
    }
    formDrawerVisible.value = true;
  }

  async function handleConvert(item: FollowDetailItem) {
    if (!canConvert.value) return;
    otherSaveParams.value = { sourcePlanId: item.id };
    realFollowSourceId.value = '';
    realFormKey.value =
      followFormKeyMap[getApiKey(item) as keyof typeof followFormKeyMap]?.followRecord ?? realFormKey.value;
    linkFormKey.value = FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER;
    needInitDetail.value = false;
    await initFormConfig();
    await initFormDetail(false, true);
    formDrawerVisible.value = true;
  }

  function handleEdit(item: FollowDetailItem) {
    otherSaveParams.value =
      props.activeType === 'followPlan' ? { converted: (item as CustomerFollowPlanListItem).converted } : {};
    realFormKey.value = followFormKeyMap[getApiKey(item) as keyof typeof followFormKeyMap]?.[
      props.activeType
    ] as FormDesignKeyEnum;
    realFollowSourceId.value = item.id;
    needInitDetail.value = true;
    formDrawerVisible.value = true;
  }

  const emptyText = computed(() => {
    if (!hasAnyPermission(props.anyPermission)) {
      return t('common.noPermission');
    }
    return props.activeType === 'followPlan' ? t('crmFollowRecord.noFollowPlan') : t('crmFollowRecord.noFollowRecord');
  });

  const planPermission: Partial<Record<followEnumType, string[]>> = {
    [FormDesignKeyEnum.LEAD]: ['CLUE_MANAGEMENT:UPDATE'],
    [FormDesignKeyEnum.CUSTOMER]: ['CUSTOMER_MANAGEMENT:UPDATE'],
    [FormDesignKeyEnum.BUSINESS]: ['OPPORTUNITY_MANAGEMENT:UPDATE'],
  };

  function getShowAction(item: FollowDetailItem) {
    if (props.followApiKey === 'myPlan') {
      const permission = planPermission[getApiKey(item) as keyof typeof followFormKeyMap];
      return hasAnyPermission(permission);
    }
    return props.showAction;
  }

  function handleAfterSave() {
    if (otherSaveParams.value.sourcePlanId) {
      otherSaveParams.value = {};
      formDrawerVisible.value = false;
      showDetailDrawer.value = false;
    }
    loadFollowList();
    notifyParentDataChanged();
    if (showDetailDrawer.value) {
      refreshDetailKey.value += 1;
    }
  }

  watch(
    () => props.refreshKey,
    (val) => {
      if (val) {
        loadFollowList(true);
      }
    }
  );

  watch(
    () => props.activeType,
    () => {
      loadFollowList(true);
    },
    { immediate: true }
  );
</script>

<style lang="less" scoped>
  .crm-follow-detail {
    @apply overflow-hidden;

    border-radius: @border-radius-medium;
    background: var(--text-n10);
  }
  :deep(.n-tabs) {
    width: auto;
  }
</style>
