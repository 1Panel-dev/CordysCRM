import type { DataSourceItem } from '@/components/business/crm-data-source-link/values';

import type { InjectionKey, Ref } from 'vue';

export interface SourceOrigin {
  // 来源详情的标识。从主列表直接打开数据源时没有上一级详情。
  key?: string;
  // 详情字段可提供刷新回调，列表仍按原有业务事件刷新。
  refreshDetail?: () => void;
}

// 例如从客户 A 的合同页签打开合同 B，key 指向 B，origin.key 指向 A。
// 合同列表继续管理自己的抽屉，跨层回退时通过 close 通知列表关闭它。
export interface TabLayer {
  key: string;
  origin: SourceOrigin;
  close: () => void;
}

interface DetailScope {
  loaded: (detail: Record<string, unknown>) => void;
}

interface DetailHost {
  open: (item: DataSourceItem, origin: SourceOrigin) => void;
  scope: (key: string) => DetailScope | undefined;
  returnTo: (key: string) => boolean;
  registerTab: (layer: TabLayer) => () => void;
}

// CrmDataSourceDetail 通过这个入口统一处理数据源跳转和关联页签回退。
export const detailHostKey: InjectionKey<DetailHost | undefined> = Symbol('dataSourceDetail');
// 表单为内部的数据源字段提供跳转来源和刷新回调。
export const sourceOriginKey: InjectionKey<SourceOrigin> = Symbol('dataSourceOrigin');
// 基本信息和关联页签共用所属详情的标识。通过函数读取，切换记录后能拿到最新值。
export const parentDetailKey: InjectionKey<() => string> = Symbol('parentDetail');

// 两种入口都按表单和记录 ID 匹配详情，避免不同表单的记录 ID 相同时误回退。
export function detailKey(formId: string, id: string) {
  return `${formId}:${id}`;
}

export default function useDataSourceDetail() {
  return inject(detailHostKey, undefined);
}

/**
 * 将关联页签中由列表控制的详情抽屉纳入多层回退。
 * formId 指定目标表单，visible 控制抽屉显隐，getId 读取抽屉当前的记录 ID。
 * 列表点击名称时先调用 returnToDetail(id)，只有返回 false 时才按原逻辑打开详情。
 */
export function useTabDetail(formId: string | Ref<string>, visible: Ref<boolean>, getId: () => string | undefined) {
  const host = useDataSourceDetail();
  const parentKey = inject(parentDetailKey, undefined);
  // 主列表没有上层详情，高级搜索没有跳转组件，均沿用原有的打开方式。
  if (!host || !parentKey) return () => false;

  // 以抽屉实际显示的记录为准。列表在关闭状态下也可能为编辑等操作切换记录 ID。
  watch(
    () => {
      const id = visible.value && getId();
      return id ? detailKey(unref(formId), id) : undefined;
    },
    (key, _, onCleanup) => {
      if (!key) return;
      const unregister = host.registerTab({
        key,
        origin: { key: parentKey() },
        close: () => {
          visible.value = false;
        },
      });
      // 普通关闭、切换记录及页签销毁都要移除登记。
      onCleanup(unregister);
    }
  );

  return (id: string) => {
    const key = detailKey(unref(formId), id);
    // 目标就是页签所属详情时保持原样。更早打开的详情交给 host 查找并回退。
    return key === parentKey() || host.returnTo(key);
  };
}
