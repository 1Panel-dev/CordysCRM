import { defineStore } from 'pinia';
import { TabPaneProps } from 'naive-ui';

import { OperatorEnum } from '@lib/shared/enums/commonEnum';
import { CustomerSearchTypeEnum } from '@lib/shared/enums/customerEnum';
import { FieldTypeEnum, FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import { OpportunitySearchTypeEnum } from '@lib/shared/enums/opportunityEnum';
import type { SortParams, TableDraggedParams } from '@lib/shared/models/common';
import type { CustomFormUserViewItem } from '@lib/shared/models/customForm';
import type { OpportunityStageConfig } from '@lib/shared/models/opportunity';
import type { ViewItem } from '@lib/shared/models/view';

import { ConditionsItem, FilterFormItem, filterOptionKeyMap } from '@/components/pure/crm-advance-filter/type';
import {
  internalConditionsMap,
  nonFixedInternalViewIds,
  viewApiMap,
} from '@/components/business/crm-view-select/config';

import { getOpportunityStageConfig } from '@/api/modules';
import { TabType } from '@/hooks/useHiddenTab';
import useLocalForage from '@/hooks/useLocalForage';
import useAppStore from '@/store/modules/app';
import useUserStore from '@/store/modules/user';

type ViewType = TabType | FormDesignKeyEnum.CUSTOM_FORM;

function getViewApiArgs(type: ViewType, customFormId?: string, ...args: unknown[]) {
  return type === FormDesignKeyEnum.CUSTOM_FORM ? [customFormId, ...args] : args;
}

export function resolveActiveView(views: ViewItem[], lastId: string | null) {
  return views.find((item) => item.enable && item.id === lastId) ?? views.find((item) => item.enable && item.fixed);
}

// 视图
const useViewStore = defineStore('view', {
  state: () => ({
    // 自定义表单的可选视图和上次选择随组织、用户和表单隔离。
    customViews: {} as Record<string, ViewItem[]>,
    internalViews: {} as Record<string, ViewItem[]>,
  }),
  actions: {
    getViewKey(type: ViewType, customFormId?: string) {
      if (type !== FormDesignKeyEnum.CUSTOM_FORM) return type;
      return `custom-form-${useAppStore().orgId}-${useUserStore().userInfo.id}-${customFormId}`;
    },

    async getInternalViews(key: string): Promise<ViewItem[]> {
      const { getItem } = useLocalForage();
      const data = await getItem<ViewItem[]>(`internal_views_${key}`);
      return data ?? [];
    },

    async setInternalViews(key: string, data: ViewItem[]) {
      const { setItem } = useLocalForage();
      await setItem(`internal_views_${key}`, data);
    },

    async getActiveView(key: string) {
      const { getItem } = useLocalForage();
      const data = await getItem<string>(`active-view-${key}`);
      return data;
    },

    async setActiveView(key: string, viewId: string) {
      const { setItem } = useLocalForage();
      await setItem(`active-view-${key}`, viewId);
    },

    async getViewSort(tableKey: string, viewId: string) {
      const { getItem } = useLocalForage();
      const data = await getItem<SortParams>(`view-sort-${tableKey}-${viewId}`);
      return data;
    },

    async setViewSort(tableKey: string, viewId: string, data: SortParams) {
      const { setItem } = useLocalForage();
      await setItem(`view-sort-${tableKey}-${viewId}`, data);
    },

    async getOpportunitySuccessStageOption() {
      try {
        const stageConfig: OpportunityStageConfig = await getOpportunityStageConfig();
        const successStage = stageConfig?.stageConfigList?.find((i) => i.type === 'END' && i.rate === '100');
        return [
          {
            dataIndex: 'stage',
            type: FieldTypeEnum.SELECT_MULTIPLE,
            operator: OperatorEnum.IN,
            value: [successStage?.id],
          },
        ];
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
        return [
          {
            dataIndex: 'stage',
            type: FieldTypeEnum.SELECT_MULTIPLE,
            operator: OperatorEnum.IN,
            value: [],
          },
        ];
      }
    },
    async resolveTypeOptions(type: ViewType) {
      switch (type) {
        case FormDesignKeyEnum.BUSINESS:
          return {
            opportunitySuccessOptions: await this.getOpportunitySuccessStageOption(),
          };
        default:
          return {};
      }
    },
    resolveInternalConditionList(params: {
      type: ViewType;
      tabName: string;
      optionItem: Record<string, any>;
    }): FilterFormItem[] {
      const { type, tabName, optionItem } = params;
      // 商机成功阶段
      if (tabName === OpportunitySearchTypeEnum.OPPORTUNITY_SUCCESS) {
        return optionItem.opportunitySuccessOptions ?? [];
      }
      // 报价单我的视图
      if (type === FormDesignKeyEnum.OPPORTUNITY_QUOTATION && tabName === CustomerSearchTypeEnum.SELF) {
        return internalConditionsMap[CustomerSearchTypeEnum.SELF_QUOTATION] ?? [];
      }
      return internalConditionsMap[tabName] ?? [];
    },
    async buildInternalViews(type: ViewType, internalList: TabPaneProps[], customFormId?: string) {
      const userStore = useUserStore();

      const key = this.getViewKey(type, customFormId);
      const stored = await this.getInternalViews(key);
      const listMap = internalList.reduce<Record<string, TabPaneProps>>((map, item) => {
        map[item.name as string] = item;
        return map;
      }, {});

      const storedIds = new Set(stored.map((i) => i.id));

      const optItem = (await this.resolveTypeOptions(type)) ?? null;
      const merged = [
        // 优先使用 stored 的顺序和设置
        ...stored
          .filter((item) => listMap[item.id])
          .map((item) => {
            const def = listMap[item.id];
            return {
              ...item,
              name: def.tab as string,
              list: this.resolveInternalConditionList({
                type,
                tabName: def.name as string,
                optionItem: optItem,
              }),
              type: 'internal',
              searchMode: item.searchMode ?? 'AND',
            } as ViewItem;
          }),

        // 添加 stored 中没有的新项
        ...internalList
          .filter((item) => !storedIds.has(item.name as string))
          .map(
            (item) =>
              ({
                id: item.name as string,
                name: item.tab as string,
                enable: true,
                fixed: !nonFixedInternalViewIds.has(item.name as string),
                type: 'internal',
                searchMode: 'AND',
                list: this.resolveInternalConditionList({
                  type,
                  tabName: item.name as string,
                  optionItem: optItem,
                }),
              } as ViewItem)
          ),
      ];
      // admin 不显示部门视图
      return userStore.userInfo.id === 'admin'
        ? merged.filter((item) => item.id !== CustomerSearchTypeEnum.DEPARTMENT)
        : merged;
    },

    async loadInternalViews(type: ViewType, internalList: TabPaneProps[], customFormId?: string) {
      const key = this.getViewKey(type, customFormId);
      const views = await this.buildInternalViews(type, internalList, customFormId);
      this.internalViews[key] = views;
      await this.setInternalViews(key, views);
    },

    async loadCustomViews(type: ViewType, customFormId?: string) {
      try {
        const key = this.getViewKey(type, customFormId);
        const views = await viewApiMap.list[type](...getViewApiArgs(type, customFormId));
        this.customViews[key] =
          type === FormDesignKeyEnum.CUSTOM_FORM
            ? (views as CustomFormUserViewItem[]).map((item) => ({
                ...item,
                type: 'custom',
                searchMode: 'AND',
                list: [],
              }))
            : views;
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
      }
    },

    // 获取详情
    async getViewDetail(type: ViewType, option: ViewItem, customFormId?: string) {
      let res: ViewItem;
      if (option.type === 'internal') {
        res = option;
      } else {
        try {
          res = await viewApiMap.detail[type](...getViewApiArgs(type, customFormId, option.id));
          res.list = (res.conditions ?? []).map((item: ConditionsItem) => {
            const values = Array.isArray(item.value) ? item.value : [item.value];
            const options =
              res.optionMap?.[item.name as string]?.filter((i: { id: string; name: string }) =>
                values.includes(i.id)
              ) ?? [];
            const keyText = filterOptionKeyMap[item.type as FieldTypeEnum];

            return {
              ...item,
              dataIndex: item.name,
              ...(keyText ? { [keyText]: options } : {}),
            } as FilterFormItem;
          });
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
          return {};
        }
      }
      return {
        name: res.name,
        list: res.list,
        searchMode: res.searchMode,
      };
    },

    // 拖拽
    async toggleDrag(type: ViewType, params: TableDraggedParams, customFormId?: string) {
      const key = this.getViewKey(type, customFormId);
      const internalViews = this.internalViews[key] ?? [];
      const isInternal = internalViews.some((item) => item.id === params.moveId);
      if (isInternal) {
        const movedItem = internalViews.splice(params.oldIndex, 1)[0];
        internalViews.splice(params.newIndex, 0, movedItem);
        await this.setInternalViews(key, internalViews);
      } else {
        try {
          await viewApiMap.drag[type](...getViewApiArgs(type, customFormId, params));
          await this.loadCustomViews(type, customFormId);
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      }
    },

    // 固定/取消固定
    async toggleFixed(type: ViewType, option: ViewItem, customFormId?: string) {
      if (option.type === 'internal') {
        const key = this.getViewKey(type, customFormId);
        const view = this.internalViews[key]?.find((item) => item.id === option.id);
        if (!view) return;
        view.fixed = !view.fixed;
        await this.setInternalViews(key, this.internalViews[key]);
      } else {
        try {
          await viewApiMap.fixed[type](...getViewApiArgs(type, customFormId, option.id));
          await this.loadCustomViews(type, customFormId);
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      }
    },

    async toggleEnabled(type: ViewType, option: ViewItem, customFormId?: string) {
      if (option.type === 'internal') {
        const key = this.getViewKey(type, customFormId);
        const view = this.internalViews[key]?.find((item) => item.id === option.id);
        if (!view) return;
        view.enable = !view.enable;
        await this.setInternalViews(key, this.internalViews[key]);
      } else {
        try {
          await viewApiMap.enable[type](...getViewApiArgs(type, customFormId, option.id));
        } catch (error) {
          // eslint-disable-next-line no-console
          console.log(error);
        }
      }
    },
  },
});

export default useViewStore;
