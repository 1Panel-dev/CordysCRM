import { createGlobalState } from '@vueuse/core';

import type { FollowConditions, FollowType } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';

import { getFollowPlanTab, getFollowPlanViewList, getFollowRecordTab, getFollowRecordViewList } from '@/api/modules';
import useHiddenTab from '@/hooks/useHiddenTab';
import useAppStore from '@/store/modules/app';
import useUserStore from '@/store/modules/user';
import useViewStore, { resolveActiveView } from '@/store/modules/view';

// 切换跟进页面时列表会卸载。只在当前登录会话内保留各列表的查询快照，不写入 AI 对话上下文。
export const useFollowListConditions = createGlobalState(() => {
  const app = useAppStore();
  const user = useUserStore();
  const lists = shallowRef<Partial<Record<FollowType, FollowConditions>>>({});
  watch(
    [() => app.orgId, () => user.userInfo.id],
    () => {
      lists.value = {};
    },
    { flush: 'sync' }
  );
  return lists;
});

export function useAiFollowConditions() {
  const lists = useFollowListConditions();
  const views = useViewStore();
  const defaults = new Map<FollowType, Promise<FollowConditions>>();

  // 本次登录还没打开对应列表时，按业务页的权限、启用状态和固定顺序恢复视图，不改写用户设置。
  async function loadDefault(type: FollowType) {
    const record = type === 'followRecord';
    const key = record ? FormDesignKeyEnum.FOLLOW_RECORD : FormDesignKeyEnum.FOLLOW_PLAN;
    const { getVisibleTabs } = useHiddenTab(key);
    const options = { cancelScope: 'ai-reference' };
    const [lastId, internal, custom] = await Promise.all([
      views.getActiveView(key),
      (record ? getFollowRecordTab : getFollowPlanTab)(options).then((tabs) =>
        views.buildInternalViews(key, getVisibleTabs(tabs))
      ),
      (record ? getFollowRecordViewList : getFollowPlanViewList)(options),
    ]);
    const view = resolveActiveView([...internal, ...custom], lastId);
    if (!view) throw new Error(`No active view for ${type}`);
    return { viewId: view.id };
  }

  return async (type: FollowType) => {
    const query = lists.value[type];
    if (query) return query;
    let pending = defaults.get(type);
    if (!pending) {
      pending = loadDefault(type).catch((error) => {
        defaults.delete(type);
        throw error;
      });
      defaults.set(type, pending);
    }
    const fallback = await pending;
    return lists.value[type] ?? fallback;
  };
}
