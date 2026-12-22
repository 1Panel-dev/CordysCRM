<template>
  <CrmPageWrapper :title="formCreateTitle">
    <van-form ref="formRef" class="crm-form" required="auto">
      <van-cell-group inset>
        <template v-for="item in mobileFieldList" :key="item.id">
          <component
            :is="getItemComponent(item)"
            v-if="item.show !== false && item.readable"
            v-model:value="formDetail[item.id]"
            :field-config="item.resourceFieldId ? { ...item, rules: [] } : item"
            v-bind="getItemExtraProps(item)"
            @change="(value: any, source: Record<string, any>[], dataSourceFormFields?: FormCreateField[]) => handleFieldChange(value, source, item, dataSourceFormFields)"
          />
        </template>
      </van-cell-group>
    </van-form>
    <template #footer>
      <div class="flex items-center gap-[16px]">
        <van-button
          type="default"
          class="crm-button-primary--secondary !rounded-[var(--border-radius-small)] !text-[16px]"
          block
          :disabled="loading"
          @click="router.back"
        >
          {{ t('common.cancel') }}
        </van-button>
        <van-button
          type="primary"
          class="!rounded-[var(--border-radius-small)] !text-[16px]"
          :loading="loading"
          block
          @click="handleSave"
        >
          {{ route.query.needInitDetail === 'Y' ? t('common.update') : t('common.create') }}
        </van-button>
        <van-button
          v-if="reviewAction.visible"
          type="primary"
          class="!rounded-[var(--border-radius-small)] !text-[16px]"
          :disabled="loading"
          :loading="reviewLoading"
          block
          @click="handleReview"
        >
          {{ reviewAction.text }}
        </van-button>
      </div>
    </template>
    <ChangeDescriptionPopup v-model:show="showChangeDescription" @confirm="handleChangeDescriptionConfirm" />
  </CrmPageWrapper>
</template>

<script setup lang="ts">
  import { useRoute, useRouter } from 'vue-router';
  import { FormInstance } from 'vant';
  import { cloneDeep } from 'lodash-es';

  import { FieldRuleEnum, FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import {
    formatFormulaResultValue,
    getDisplayFieldText,
    getFieldItemId,
    specialBusinessKeyMap,
  } from '@lib/shared/method/formCreate';
  import { createRichTextFromPlainText, getRichTextFormId } from '@lib/shared/method/richText';

  import CrmPageWrapper from '@/components/pure/crm-page-wrapper/index.vue';
  import ChangeDescriptionPopup from '@/components/business/crm-approval/changeDescriptionPopup.vue';
  import CrmFormCreateComponents from '@/components/business/crm-form-create/components';

  import { checkRepeat } from '@/api/modules';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import useFormCreateApi from '@/hooks/useFormCreateApi';
  import useFormReviewAction from '@/hooks/useFormReviewAction';
  import useUserStore from '@/store/modules/user';

  import { rules } from '@cordys/web/src/components/business/crm-form-create/config';
  import { FormCreateField, FormCreateFieldRule } from '@cordys/web/src/components/business/crm-form-create/types';
  import { safeParseFormula } from '@cordys/web/src/components/business/crm-formula-editor/utils';

  const route = useRoute();
  const router = useRouter();
  const { t } = useI18n();
  const userStore = useUserStore();
  const formKey = computed(() => route.query.formKey as FormDesignKeyEnum);
  const isEdit = computed(() => route.query.needInitDetail === 'Y');

  const formRef = ref<FormInstance>();

  const lastPageParams = window.history.state.params ? JSON.parse(window.history.state.params) : null; // 获取上个页面带过来的表格查询参数

  const {
    fieldList,
    formDetail,
    originFormDetail,
    loading,
    formCreateTitle,
    initFormConfig,
    initFormDetail,
    saveForm,
    initFormShowControl,
    detail,
  } = useFormCreateApi({
    formKey: formKey.value,
    sourceId: ref(route.query.id as string),
    needInitDetail: isEdit.value,
    initialSourceName: route.query.initialSourceName as string,
    otherSaveParams: lastPageParams,
  });
  const { reviewLoading, reviewByResourceId } = useApprovalResourceAction({
    formKey,
  });
  const { reviewAction, shouldConfirmUpdateChange, initApprovalReviewConfig } = useFormReviewAction({
    formKey,
    isEdit,
    approvalStatus: computed(() => detail.value?.approvalStatus),
    detail,
  });

  const mobileFieldList = computed(() => {
    return fieldList.value.filter((item) => item.mobile !== false);
  });
  const formulaDataSource = ref<Record<string, { parserName: boolean; options: Record<string, any>[] }>>({});
  const evaluationNow = ref<Date | null>(new Date());
  const formulaFormContext = computed(() => ({
    fields: fieldList.value,
    formulaDataSource: formulaDataSource.value,
    evaluationNow: evaluationNow.value,
  }));

  provide('formFieldsProvider', readonly(formulaFormContext));
  const showChangeDescription = ref(false);

  function getItemComponent(item: FormCreateField) {
    const { type } = item;
    if (type === FieldTypeEnum.RICH_TEXT) return CrmFormCreateComponents.advancedComponents.richText;
    if (type === FieldTypeEnum.INPUT || item.resourceFieldId) {
      return CrmFormCreateComponents.basicComponents.singleText;
    }
    if (type === FieldTypeEnum.TEXTAREA) {
      return CrmFormCreateComponents.basicComponents.textarea;
    }
    if (type === FieldTypeEnum.FORMULA) {
      return CrmFormCreateComponents.advancedComponents.formula;
    }
    if (type === FieldTypeEnum.INPUT_NUMBER) {
      return CrmFormCreateComponents.basicComponents.inputNumber;
    }
    if (type === FieldTypeEnum.DATE_TIME) {
      return CrmFormCreateComponents.basicComponents.datePicker;
    }
    if (type === FieldTypeEnum.RADIO) {
      return CrmFormCreateComponents.basicComponents.radio;
    }
    if (type === FieldTypeEnum.CHECKBOX) {
      return CrmFormCreateComponents.basicComponents.checkbox;
    }
    if (type === FieldTypeEnum.SELECT) {
      return CrmFormCreateComponents.basicComponents.pick;
    }
    if (type === FieldTypeEnum.SELECT_MULTIPLE) {
      return CrmFormCreateComponents.basicComponents.multiplePick;
    }
    if (type === FieldTypeEnum.DIVIDER) {
      return CrmFormCreateComponents.basicComponents.divider;
    }
    if (type === FieldTypeEnum.LOCATION) {
      return CrmFormCreateComponents.advancedComponents.location;
    }
    if (type === FieldTypeEnum.PHONE) {
      return CrmFormCreateComponents.advancedComponents.phone;
    }
    if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(type)) {
      return CrmFormCreateComponents.advancedComponents.dataSource;
    }
    if (type === FieldTypeEnum.SERIAL_NUMBER) {
      return CrmFormCreateComponents.advancedComponents.serialNumber;
    }
    if (
      [
        FieldTypeEnum.MEMBER,
        FieldTypeEnum.MEMBER_MULTIPLE,
        FieldTypeEnum.DEPARTMENT,
        FieldTypeEnum.DEPARTMENT_MULTIPLE,
      ].includes(type)
    ) {
      return CrmFormCreateComponents.basicComponents.memberSelect;
    }
    if (type === FieldTypeEnum.PICTURE) {
      return CrmFormCreateComponents.advancedComponents.upload;
    }
    if (type === FieldTypeEnum.LINK) {
      return CrmFormCreateComponents.advancedComponents.link;
    }
    if (type === FieldTypeEnum.ATTACHMENT) {
      return CrmFormCreateComponents.advancedComponents.file;
    }
    if (type === FieldTypeEnum.INDUSTRY) {
      return CrmFormCreateComponents.advancedComponents.industry;
    }
    if (type === FieldTypeEnum.STATISTIC) {
      return CrmFormCreateComponents.advancedComponents.statistic;
    }
  }

  function getItemExtraProps(item: FormCreateField) {
    const extraProps: Record<string, any> = {};
    if (item.type === FieldTypeEnum.RICH_TEXT) {
      const formId = getRichTextFormId(formKey.value, route.query.customFormId?.toString());
      extraProps.approvalTaskId = lastPageParams?.approvalTaskId;
      if (formId) {
        extraProps.uploadParams = {
          formId,
          fieldId: item.id,
          resourceId: isEdit.value ? route.query.id : undefined,
          approvalTaskId: lastPageParams?.approvalTaskId,
        };
      }
    }

    if (
      [
        FieldTypeEnum.INPUT,
        FieldTypeEnum.TEXTAREA,
        FieldTypeEnum.INPUT_NUMBER,
        FieldTypeEnum.DATE_TIME,
        FieldTypeEnum.RADIO,
        FieldTypeEnum.CHECKBOX,
        FieldTypeEnum.SELECT,
        FieldTypeEnum.SELECT_MULTIPLE,
        FieldTypeEnum.LOCATION,
        FieldTypeEnum.PHONE,
        FieldTypeEnum.INDUSTRY,
        FieldTypeEnum.MEMBER,
        FieldTypeEnum.MEMBER_MULTIPLE,
        FieldTypeEnum.DEPARTMENT,
        FieldTypeEnum.DEPARTMENT_MULTIPLE,
        FieldTypeEnum.DATA_SOURCE,
        FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        FieldTypeEnum.FORMULA,
        FieldTypeEnum.STATISTIC,
      ].includes(item.type)
    ) {
      extraProps.needInitDetail = route.query.needInitDetail === 'Y';
    }

    if (item.type === FieldTypeEnum.INPUT && item.defaultValueType === 'formula') {
      extraProps.needInitDetail = route.query.needInitDetail === 'Y';
      extraProps.formDetail = formDetail.value;
      extraProps.path = item.id;
    }

    if (
      [
        FieldTypeEnum.DATA_SOURCE,
        FieldTypeEnum.DATA_SOURCE_MULTIPLE,
        FieldTypeEnum.FORMULA,
        FieldTypeEnum.STATISTIC,
      ].includes(item.type)
    ) {
      extraProps.formDetail = formDetail.value;
    }

    if ([FieldTypeEnum.FORMULA, FieldTypeEnum.STATISTIC].includes(item.type)) {
      extraProps.path = item.id;
    }

    if (item.type === FieldTypeEnum.STATISTIC) {
      extraProps.sourceId = route.query.id;
    }

    return extraProps;
  }

  function handleFieldChange(
    value: any,
    source: Record<string, any>[],
    item: FormCreateField,
    dataSourceFormFields?: FormCreateField[]
  ) {
    if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type)) {
      formulaDataSource.value[item.id] = {
        parserName: true,
        options: source,
      };
    }

    // 控制显示规则
    if (item.showControlRules?.length) {
      initFormShowControl();
    }
    if (item.type === FieldTypeEnum.DATA_SOURCE && item.showFields?.length) {
      // 数据源显示字段联动
      const showFields = fieldList.value.filter((f) => f.resourceFieldId === item.id);
      showFields.forEach((field) => {
        const target = source.find((s) => value.includes(s.id));
        const fieldValue =
          field.businessKey && specialBusinessKeyMap[field.businessKey]
            ? target?.[specialBusinessKeyMap[field.businessKey]]
            : target?.[field.businessKey || getFieldItemId(field)];
        formDetail.value[field.id] =
          field.type === FieldTypeEnum.FORMULA
            ? formatFormulaResultValue(fieldValue, field)
            : getDisplayFieldText(field, fieldValue);
      });
    }
  }

  function initFormulaDataSourceRemark() {
    formulaDataSource.value = {};
    const fieldMap = new Map(fieldList.value.map((item) => [item.id, item]));

    fieldList.value.forEach((item) => {
      if (![FieldTypeEnum.FORMULA, FieldTypeEnum.INPUT, FieldTypeEnum.SERIAL_NUMBER].includes(item.type)) return;

      const { fields } = safeParseFormula(item.formula ?? '');
      fields?.forEach((formulaField: { fieldId: string; fieldType: FieldTypeEnum }) => {
        const targetField = fieldMap.get(formulaField.fieldId);
        let options: Record<string, any>[] | undefined;

        if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(formulaField.fieldType)) {
          options = isEdit.value ? targetField?.initialOptions ?? [] : [];
        } else if (formulaField.fieldType === FieldTypeEnum.SELECT) {
          options = targetField?.options ?? [];
        }

        if (options) {
          formulaDataSource.value[formulaField.fieldId] = {
            parserName: true,
            options,
          };
        }
      });
    });
  }

  function buildSavePayload() {
    const result = cloneDeep(formDetail.value);
    fieldList.value.forEach((item) => {
      if (item.type === FieldTypeEnum.DATA_SOURCE && Array.isArray(result[item.id])) {
        // 处理数据源字段，单选传单个值
        result[item.id] = result[item.id]?.[0] || '';
      }
      if (item.type === FieldTypeEnum.PHONE) {
        // 去空格
        result[item.id] = result[item.id]?.replace(/[\s\uFEFF\xA0]+/g, '');
      }
      if (item.type === FieldTypeEnum.INPUT_NUMBER && result[item.id] === '-') {
        result[item.id] = null;
      }
      if ([FieldTypeEnum.SUB_PRICE, FieldTypeEnum.SUB_PRODUCT].includes(item.type)) {
        result[item.id] = result[item.id] || [];
      }
    });

    return result;
  }

  function getSavedResourceId(res: any) {
    if (typeof res === 'string') {
      return res;
    }

    return res?.id || res?.data?.id || route.query.id?.toString() || '';
  }

  async function handleSave() {
    try {
      await formRef.value?.validate();
      if (shouldConfirmUpdateChange.value) {
        showChangeDescription.value = true;
        return;
      }
      saveForm(buildSavePayload(), () => router.back());
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function handleChangeDescriptionConfirm(comment: string) {
    try {
      await formRef.value?.validate();
      saveForm({ ...buildSavePayload(), comment }, () => router.back());
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  async function handleReview() {
    try {
      await formRef.value?.validate();
      const result = buildSavePayload();
      const res = await saveForm(result, undefined, true);
      const resourceId = getSavedResourceId(res);
      await reviewByResourceId(resourceId, {
        onSuccess: async () => {
          await router.back();
        },
      });
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  onBeforeMount(async () => {
    initApprovalReviewConfig();
    await initFormConfig();
    initFormulaDataSourceRemark();
    if (route.query.id && route.query.needInitDetail === 'Y') {
      // 编辑页需要等详情和 originFormDetail 初始化完成，否则保存校验可能拿不到旧值而误触发 repeat 接口。
      await initFormDetail();
      initFormulaDataSourceRemark();
    }
  });

  function getRuleType(item: FormCreateField) {
    if (
      item.type === FieldTypeEnum.SELECT_MULTIPLE ||
      item.type === FieldTypeEnum.CHECKBOX ||
      item.type === FieldTypeEnum.INPUT_MULTIPLE ||
      item.type === FieldTypeEnum.MEMBER_MULTIPLE ||
      item.type === FieldTypeEnum.DEPARTMENT_MULTIPLE ||
      [FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type) ||
      item.type === FieldTypeEnum.PICTURE ||
      item.type === FieldTypeEnum.ATTACHMENT
    ) {
      return 'array';
    }
    if (item.type === FieldTypeEnum.DATE_TIME) {
      return 'date';
    }
    if (item.type === FieldTypeEnum.INPUT_NUMBER) {
      return 'number';
    }
    return 'string';
  }

  function createValidatorRule(item: FormCreateField, rule: FormCreateFieldRule): FormCreateFieldRule | null {
    const staticRule: any = cloneDeep(rules.find((e) => e.key === rule.key));
    if (!staticRule) return null;

    if (staticRule.key === FieldRuleEnum.UNIQUE) {
      // 唯一性校验
      staticRule.trigger = 'onBlur';
      staticRule.validator = async (value: string) => {
        if (!value.length || formDetail.value[item.id] === originFormDetail.value[item.id]) {
          return true;
        }

        const info = await checkRepeat({
          id: item.id,
          value,
          formKey:
            route.query.formKey !== FormDesignKeyEnum.CUSTOMER_CONTACT
              ? (route.query.formKey as FormDesignKeyEnum)
              : FormDesignKeyEnum.CONTACT,
        });
        if (info.repeat) {
          return info.name?.length
            ? t('formCreate.repeatTip', { name: info.name })
            : t('formCreate.repeatTipWithoutName');
        }
        return true;
      };
    } else {
      staticRule.regex = rule.regex; // 正则表达式(目前没有)是配置到后台存储的，需要读取
      staticRule.message = t(staticRule.message as string, { value: t(item.name) });
      staticRule.type = getRuleType(item);
      staticRule.trigger = 'onBlur';
      if ([FieldTypeEnum.DATA_SOURCE, FieldTypeEnum.DATA_SOURCE_MULTIPLE].includes(item.type)) {
        staticRule.trigger = 'none';
      }
    }

    return staticRule;
  }

  watch(
    () => mobileFieldList.value,
    () => {
      mobileFieldList.value.forEach((item) => {
        if (!isEdit.value && !formDetail.value[item.id]) {
          let defaultValue = item.defaultValue || '';
          if (item.type === FieldTypeEnum.RICH_TEXT && !item.resourceFieldId) {
            defaultValue = createRichTextFromPlainText(item.defaultValue);
          }
          if ([FieldTypeEnum.DATE_TIME, FieldTypeEnum.INPUT_NUMBER].includes(item.type)) {
            defaultValue = Number(defaultValue) || null;
          }
          if (getRuleType(item) === 'array') {
            defaultValue = defaultValue || [];
          }
          formDetail.value[item.id] = defaultValue;
        }
        const fullRules: FormCreateFieldRule[] = [];
        (item.rules || []).forEach((rule) => {
          const staticRule = createValidatorRule(item, rule);
          if (staticRule) {
            fullRules.push(staticRule);
          }
        });
        item.rules = fullRules;
        if ([FieldTypeEnum.MEMBER, FieldTypeEnum.MEMBER_MULTIPLE].includes(item.type) && item.hasCurrentUser) {
          item.defaultValue =
            item.type === FieldTypeEnum.MEMBER_MULTIPLE ? [userStore.userInfo.id] : userStore.userInfo.id;
          item.initialOptions = [
            ...(item.initialOptions || []),
            {
              id: userStore.userInfo.id,
              name: userStore.userInfo.name,
            },
          ].filter((option, index, self) => self.findIndex((o) => o.id === option.id) === index);
        } else if (
          [FieldTypeEnum.DEPARTMENT, FieldTypeEnum.DEPARTMENT_MULTIPLE].includes(item.type) &&
          item.hasCurrentUserDept
        ) {
          item.defaultValue =
            item.type === FieldTypeEnum.DEPARTMENT_MULTIPLE
              ? [userStore.userInfo.departmentId]
              : userStore.userInfo.departmentId;
          item.initialOptions = [
            ...(item.initialOptions || []),
            {
              id: userStore.userInfo.departmentId,
              name: userStore.userInfo.departmentName,
            },
          ].filter((option, index, self) => self.findIndex((o) => o.id === option.id) === index);
        }
      });
      nextTick(() => {
        initFormShowControl();
      });
    }
  );
</script>

<style lang="less" scoped></style>
