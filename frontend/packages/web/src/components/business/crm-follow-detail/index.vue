<template>
  <div :class="`crm-follow-detail p-[24px] ${props.wrapperClass}`">
    <div class="mb-[16px] flex items-center justify-between">
      <div>
        <n-button v-if="showAdd && canAdd" type="primary" @click="handleAdd">
          {{ t(props.activeType === 'followPlan' ? 'crmFollowRecord.writePlan' : 'crmFollowRecord.writeRecord') }}
        </n-button>
      </div>
      <div class="flex gap-[12px]">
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
    <n-spin :show="loading" class="h-full">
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
      :other-save-params="props.activeType === 'followPlan' ? otherFollowRecordSaveParams : undefined"
      @saved="handleAfterSave"
    />

    <DetailDrawer
      v-model:show="showDetailDrawer"
      :form-key="detailFormKey"
      :source-id="sourceId"
      :source-name="sourceName"
      :refresh-key="refreshDetailKey"
      :readonly="props.readonly"
      :detail="activeItem"
      @delete="handleDelete(activeItem as FollowDetailItem)"
      @edit="handleEdit(activeItem as FollowDetailItem)"
      @convert="(activeItem)=>handleConvert(activeItem as FollowDetailItem)"
      @detail-init="handleDetailInit"
      @count-change="handleCommentCountChange"
      @status-change="handleStatusChange"
    />
    />
  </div>
</template>

<script lang="ts" setup>
  import { NButton, NSpin } from 'naive-ui';
  import dayjs from 'dayjs';

  import { CustomerFollowPlanStatusEnum } from '@lib/shared/enums/customerEnum';
  import { FieldTypeEnum, FormDesignKeyEnum, FormLinkScenarioEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { CustomerFollowPlanListItem, FollowDetailItem, StatusTagKey } from '@lib/shared/models/customer';

  import type { Description } from '@/components/pure/crm-detail-card/index.vue';
  import CrmSearchInput from '@/components/pure/crm-search-input/index.vue';
  import CrmTab from '@/components/pure/crm-tab/index.vue';
  import DetailDrawer from '@/components/business/crm-follow-drawer/components/detailDrawer.vue';
  import CrmFormCreateDrawer from '@/components/business/crm-form-create-drawer/index.vue';
  import FollowRecord from './followRecord.vue';

  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import { notifyRelatedDataChanged } from '@/hooks/useRelatedDataRefresh';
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
    () => props.activeType === 'followPlan' && canEdit.value && hasAnyPermission(['FOLLOW_RECORD:ADD'])
  );

  const realFormKey = ref<FormDesignKeyEnum>(FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS);
  const detailFormKey = computed(() =>
    props.activeType === 'followPlan' ? FormDesignKeyEnum.FOLLOW_PLAN : FormDesignKeyEnum.FOLLOW_RECORD
  );
  const refreshDetailKey = ref(0);

  const sourceId = ref('');
  const sourceName = ref('');
  const showDetailDrawer = ref(false);
  const activeItem = ref<FollowDetailItem>();
  function notifyParentDataChanged() {
    if (props.parentFormKey && props.sourceId) {
      notifyRelatedDataChanged(props.parentFormKey, props.sourceId);
    }
  }
  function handleDetail(row: FollowDetailItem) {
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

  function handleDetailInit(detail?: Record<string, any>) {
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
  const activePlan = ref();
  const otherFollowRecordSaveParams = ref({
    converted: false,
  });

  const linkFormKey = ref(FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS);
  const linkScenario = ref(FormLinkScenarioEnum.PLAN_TO_RECORD);
  watch(
    () => props.parentFormKey,
    (val) => {
      if (val === FormDesignKeyEnum.CUSTOMER) {
        linkScenario.value = FormLinkScenarioEnum.CUSTOMER_TO_RECORD;
      }
      if (val === FormDesignKeyEnum.BUSINESS) {
        linkScenario.value = FormLinkScenarioEnum.OPPORTUNITY_TO_RECORD;
      }
      if (val === FormDesignKeyEnum.CLUE) {
        linkScenario.value = FormLinkScenarioEnum.CLUE_TO_RECORD;
      }
    },
    {
      immediate: true,
    }
  );
  const linkSourceId = computed(() => {
    if (linkScenario.value !== FormLinkScenarioEnum.PLAN_TO_RECORD) {
      return props.sourceId;
    }
    return activePlan.value?.id;
  });

  const { fieldList, formDetail, initFormDetail, initFormConfig, linkFormFieldMap, saveForm } = useFormCreateApi({
    formKey: computed(() => linkFormKey.value),
    sourceId: linkSourceId,
    needInitDetail: computed(() => needInitDetail.value),
    otherSaveParams: computed(() => otherFollowRecordSaveParams.value),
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
    const isClue = item.type === 'CLUE' && item.clueId?.length;
    const customerNameKey = isClue ? 'clueName' : 'customerName';
    let lastDescriptionList = [
      ...(props.followApiKey === 'myPlan' || props.activeType === 'followPlan'
        ? [
            {
              key: customerNameKey,
              label: isClue ? t('crmFollowRecord.companyName') : t('opportunity.customerName'),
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

    if (isClue) {
      lastDescriptionList = lastDescriptionList.filter((e) => !['contactName', 'phone'].includes(e.key));
    }

    return (lastDescriptionList.map((desc) => ({
      ...desc,
      value: item[desc.key as keyof FollowDetailItem],
    })) || []) as Description[];
  }

  // 编辑记录或计划
  const realFollowSourceId = ref<string | undefined>('');
  const isConverted = ref(false);
  async function handleAdd() {
    activePlan.value = undefined;
    realFormKey.value =
      (followFormKeyMap[props.followApiKey as keyof typeof followFormKeyMap]?.[
        props.activeType
      ] as FormDesignKeyEnum) ?? realFormKey.value;
    realFollowSourceId.value = props.sourceId;
    needInitDetail.value = false;
    if (props.activeType === 'followPlan') {
      isConverted.value = false;
      otherFollowRecordSaveParams.value.converted = isConverted.value;
    } else {
      linkFormKey.value = props.parentFormKey || linkFormKey.value;
      await initFormConfig();
      await initFormDetail(false, true);
    }
    formDrawerVisible.value = true;
  }

  async function handleConvert(item: FollowDetailItem) {
    if (!canConvert.value) return;
    linkScenario.value = FormLinkScenarioEnum.PLAN_TO_RECORD;
    activePlan.value = item;
    isConverted.value = true;
    otherFollowRecordSaveParams.value.converted = isConverted.value;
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
    realFormKey.value = followFormKeyMap[getApiKey(item) as keyof typeof followFormKeyMap]?.[
      props.activeType
    ] as FormDesignKeyEnum;
    realFollowSourceId.value = item.id;
    needInitDetail.value = true;
    formDrawerVisible.value = true;
    if (props.activeType === 'followPlan') {
      isConverted.value = false;
      otherFollowRecordSaveParams.value.converted = (item as CustomerFollowPlanListItem).converted;
    }
  }

  const emptyText = computed(() => {
    if (!hasAnyPermission(props.anyPermission)) {
      return t('common.noPermission');
    }
    return props.activeType === 'followPlan' ? t('crmFollowRecord.noFollowPlan') : t('crmFollowRecord.noFollowRecord');
  });

  const planPermission: Partial<Record<followEnumType, string[]>> = {
    [FormDesignKeyEnum.CLUE]: ['CLUE_MANAGEMENT:UPDATE'],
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

  // 更新计划为已转记录
  async function updatePlan() {
    linkFormKey.value = followFormKeyMap[getApiKey(activePlan.value) as keyof typeof followFormKeyMap]?.[
      props.activeType
    ] as FormDesignKeyEnum;
    realFollowSourceId.value = activePlan.value.id;
    needInitDetail.value = true;
    initFormConfig();
    await initFormDetail();
    fieldList.value.forEach((item) => {
      if (
        [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.MEMBER, FieldTypeEnum.DEPARTMENT].includes(item.type) &&
        Array.isArray(formDetail.value[item.id])
      ) {
        formDetail.value[item.id] = formDetail.value[item.id]?.[0];
      }
    });
    await saveForm(formDetail.value, false, () => ({}), true);
    isConverted.value = false;
    otherFollowRecordSaveParams.value.converted = isConverted.value;
  }

  async function handleAfterSave() {
    if (isConverted.value) {
      await updatePlan();
      showDetailDrawer.value = false;
      loadFollowList();
      notifyParentDataChanged();
      return;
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
