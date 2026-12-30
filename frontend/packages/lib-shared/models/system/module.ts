import type { FormDesignKeyEnum, FormLinkScenarioEnum } from '../../enums/formDesignEnum';
import type { FormOptionMap, ModuleField, TableQueryParams } from '../common';
import type { OptionDTO } from './business';
import type { FormCreateField } from '@cordys/web/src/components/business/crm-form-create/types';
import { MemberSelectTypeEnum, ReasonTypeEnum } from '@lib/shared/enums/moduleEnum';

export interface ModuleNavCommon {
  id?: string;
  createUser?: string;
  updateUser?: string;
  createTime?: number;
  updateTime?: number;
  organizationId?: string;
  enable: boolean;
  pos?: number;
}

// 模块首页-导航模块列表
export interface ModuleNavBaseInfoItem extends ModuleNavCommon {
  moduleKey: string;
  disabled?: boolean;
}

// 顶部导航配置
export interface ModuleNavTopItem extends ModuleNavCommon {
  navigationKey: string;
}

export interface ModuleNavItem extends ModuleNavBaseInfoItem {
  icon: string;
  key: string;
  label: string;
}

// 模块首页-导航模块排序入参
export interface ModuleSortParams {
  start: number;
  end: number;
  dragModuleId: string; // 拖拽模块ID
}

export interface SelectedUsersItem {
  id: string; // ID
  scope?: MemberSelectTypeEnum; // 范围
  name: string; // 名称
  disabled?: boolean;
  enable?: boolean;
}

export interface ModuleConditionsItem {
  column: string;
  operator: string;
  value: string;
  scope?: string[];
}

export interface OpportunityBaseInfoItem {
  name: string;
  enable: boolean;
  operator: string; // 操作符
  auto: boolean; // 自动回收
}

// 模块商机列表
export interface OpportunityItem extends OpportunityBaseInfoItem {
  id: string;
  organizationId: string;
  ownerId: string; // 管理员ID
  scopeId: string; // 范围ID
  condition: string; // 回收条件
  createUser: string;
  updateUser: string;
  createTime: number;
  updateTime: number;
  members: SelectedUsersItem[]; // 成员集合
  owners: SelectedUsersItem[]; // 管理员集合
  createUserName: string;
  updateUserName: string;
}

// 模块商机详情
export interface OpportunityDetail extends OpportunityBaseInfoItem {
  id?: string;
  conditions: ModuleConditionsItem[]; // 规则条件集合
}

export interface OpportunityParams extends OpportunityDetail {
  scopeIds: string[];
  ownerIds: string[];
}

// 线索池领取规则
export interface LeadPoolPickRuleParams {
  limitOnNumber: boolean; // 是否限制领取数量
  pickNumber?: number; // 领取数量
  limitPreOwner: boolean; // 是否限制前归属人领取
  pickIntervalDays?: number; // 领取间隔天数
  limitNew: boolean; // 是否限制新数据领取
  newPickInterval?: number; // 新数据领取间隔天数
}

// 线索池回收规则
export interface LeadPoolRecycleRuleParams {
  operator: string; // 操作符
  conditions: ModuleConditionsItem[]; // 规则条件集合
}

// 编辑线索池请求参数
export interface LeadPoolParams {
  id?: string; // ID
  name: string; // 线索池名称
  scopeIds: string[]; // 范围ID集合
  ownerIds: string[]; // 管理员ID集合
  enable: boolean; // 启用/禁用
  auto: boolean; // 自动回收
  pickRule: LeadPoolPickRuleParams; // 领取规则
  recycleRule: LeadPoolRecycleRuleParams; // 回收规则
  hiddenFieldIds: string[]; // 隐藏的表格字段
}

export interface LeadPoolForm extends Omit<LeadPoolParams, 'scopeIds' | 'ownerIds'> {
  adminIds: SelectedUsersItem[];
  userIds: SelectedUsersItem[]; // 成员ID
  hiddenFieldIds: string[]; // 隐藏的表格字段
}

// 线索池列表项
export interface LeadPoolItem {
  id: string;
  createUser: string;
  updateUser: string;
  updateUserName: string;
  createTime: number;
  updateTime: number;
  name: string;
  scopeId: string;
  organizationId: string;
  ownerId: string;
  enable: boolean;
  auto: boolean;
  members: SelectedUsersItem[];
  owners: SelectedUsersItem[];
  pickRule: LeadPoolPickRuleParams; // 领取规则
  recycleRule: LeadPoolRecycleRuleParams; // 回收规则
  fieldConfigs: {
    editable: boolean;
    enable: boolean;
    fieldId: string;
    fieldName: string;
  }[]; // 隐藏的表格字段
}

// 库容参数
export interface CapacityParams {
  scopeIds: string[]; // 范围ID集合
  capacity?: number; // 容量
}

// 库容列表项
export interface CapacityItem {
  id: string;
  createUser: string;
  updateUser: string;
  createTime: number;
  updateTime: number;
  organizationId: string;
  scopeId: string;
  capacity: number;
  members: SelectedUsersItem[];
  filters?: { column: 'string'; operator: 'string'; value: 'string' }[];
}

// 表单设计保存参数
export type FormFooterDirection = 'flex-row' | 'flex-row-reverse' | 'justify-center';
export interface FormActionButton {
  text: string;
  enable: boolean;
}
export interface FormFieldLinkItem {
  current: string;
  link: string;
  enable: boolean;
}
export interface FormConfigLinkScenarioItem {
  key: FormLinkScenarioEnum;
  linkFields: FormFieldLinkItem[];
}
export type FormConfigLinkProp = Partial<Record<FormDesignKeyEnum, FormConfigLinkScenarioItem[]>>;
export type FormViewSize = 'small' | 'medium' | 'large';
export interface FormDetailTabConfig {
  id: string; // 详情标签配置 ID，用于保存后稳定标识标签及隔离列表缓存。
  name: string; // 详情页中展示的标签名称。
  relatedForm?: OptionDTO; // 关联表单，id 用于查询对应表单配置，name 用于回显。
  relatedField?: OptionDTO; // 关联表单中指向当前表单的数据源字段，id 用作列表筛选条件。
  enable: boolean; // 是否在当前表单详情页展示该标签。
  internalKey?: string; // 系统历史标签的稳定标识；为空时表示用户新增的关联标签。
}

export interface FormDetailTabOption {
  id: string; // 内置标签或关联表单的标识。
  name: string; // 内置标签或关联表单的名称。
  sourceTypeFields: OptionDTO[]; // 关联表单中，数据源指向当前表单的字段候选项。
  internalKey?: string; // 内置标签标识；关联表单候选项为空。
}

export interface FormDetailTabQuery {
  relatedFormId: string; // 关联表单 ID，用于查询自定义关联标签的数据。
  relatedFieldId: string; // 关联字段 ID，用于筛选当前详情记录关联的数据。
}

export interface FormDetailTabPageQuery extends TableQueryParams, FormDetailTabQuery {}

export interface FormSubmitValidationRule {
  enable: boolean;
  formula: string;
  message: string;
  allowIgnore: boolean;
}

// 提交校验规则在进度弹窗中的执行状态
export type FormSubmitValidationRuleStatus = 'pending' | 'pass' | 'fail' | 'ignored' | 'skipped';

export interface FormConfig {
  layout: number;
  labelPos: 'left' | 'top';
  inputWidth: 'custom' | 'full';
  optBtnContent: FormActionButton[];
  optBtnPos: FormFooterDirection;
  viewSize?: FormViewSize;
  linkProp?: FormConfigLinkProp;
  detailTabs?: FormDetailTabConfig[];
  validationRules?: FormSubmitValidationRule[];
}

export interface SaveFormDesignConfigParams {
  formKey: FormDesignKeyEnum;
  fields: FormCreateField[];
  formProp: FormConfig;
}

export interface FormDesignConfigDetailParams {
  fields: FormCreateField[];
  formProp: FormConfig;
}

export interface FormDesignDataSourceTableQueryParams extends TableQueryParams {
  field?: string;
}

export interface ReasonParams {
  id?: string;
  name: string;
  module: ReasonTypeEnum;
}

export interface UpdateReasonEnableParams {
  module: ReasonTypeEnum;
  enable: boolean;
}

export interface ReasonItem {
  id: string;
  createUser: string;
  updateUser: string;
  createTime: number;
  updateTime: number;
  name: string;
  module: ReasonTypeEnum;
  type: string;
  organizationId: string;
}

export interface ReasonConfig {
  enable: boolean;
  dictList: ReasonItem[];
}

export interface SortReasonParams {
  dragDictId: string; // 拖拽元素id
  start: number; // 排序前
  end: number; // 排序后
}

export interface DefaultSearchSetFormModel {
  searchFields: Record<string, any>;
  resultDisplay: boolean;
  sortSetting: string[];
}

export interface CheckRepeatParams {
  id: string;
  value: string;
  formKey: string;
}

export interface CheckRepeatInfo {
  repeat: boolean;
  name: string;
}

export interface GetRefDataSourceFieldParams {
  sourceIds: string[];
  dataSourceType: string;
}

export interface RefDataSourceFieldItem {
  id: string;
  moduleFields: ModuleField[];
  optionMap?: FormOptionMap;
  [key: string]: any;
}
