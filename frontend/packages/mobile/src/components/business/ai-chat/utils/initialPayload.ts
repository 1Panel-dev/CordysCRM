import { useTabStatus } from 'vant';

import type { AiChatAttachment } from '@lib/shared/ai-chat';
import { describeListScope } from '@lib/shared/ai-chat/composables/useAiBusiness';
import { toAiReference } from '@lib/shared/ai-chat/composables/useAiReferenceSearch';
import type { AiEntityType, AiPageContext } from '@lib/shared/models/ai';

import type { TabPaneProps } from '@/hooks/useHiddenTab';

import { AppRouteEnum } from '@/enums/routeEnum';

import type { RouteLocationNormalizedLoaded } from 'vue-router';

type MobilePage = AiPageContext & { page: AiEntityType };
type PageSource = (route: RouteLocationNormalizedLoaded) => MobilePage | undefined;
const sourcesKey: InjectionKey<Set<PageSource>> = Symbol('aiMobilePageSources');
const listRoutes = {
  customer: AppRouteEnum.CUSTOMER_INDEX,
  contact: AppRouteEnum.CUSTOMER_INDEX,
  lead: AppRouteEnum.LEAD_INDEX,
  opportunity: AppRouteEnum.OPPORTUNITY_INDEX,
  followRecord: AppRouteEnum.WORKBENCH_INDEX,
  followPlan: AppRouteEnum.WORKBENCH_INDEX,
};
const detailRoutes = {
  customer: AppRouteEnum.CUSTOMER_DETAIL,
  contact: AppRouteEnum.CONTACT_DETAIL,
  lead: AppRouteEnum.LEAD_DETAIL,
  opportunity: AppRouteEnum.OPPORTUNITY_DETAIL,
  followRecord: AppRouteEnum.FOLLOW_DETAIL,
  followPlan: AppRouteEnum.FOLLOW_DETAIL,
};

function usePageSource(read: PageSource) {
  const sources = inject(sourcesKey, null);
  if (!sources) return;
  // 列表在 setup 中异步加载表单，切页后可先识别模块，等筛选项就绪后再读取具体条件。
  sources.add(read);
  onActivated(() => sources.add(read));
  onDeactivated(() => sources.delete(read));
  onScopeDispose(() => sources.delete(read));
}

export function useAiMobileList(
  page: keyof typeof listRoutes,
  list: Readonly<Ref<{ loadedQuery?: Record<string, unknown> } | undefined>>,
  tabList: Ref<TabPaneProps[]>,
  visible?: Readonly<Ref<boolean>>
) {
  const activeTab = useTabStatus();
  // Vant 会保留已访问的标签页，仅在打开助手时读取当前可见的列表。
  usePageSource((route) => {
    if (route.name !== listRoutes[page] || activeTab?.value === false || visible?.value === false) return undefined;
    // 只带入当前列表成功加载的查询，输入中的搜索词和未成功的筛选不作为上下文。
    const query = list.value?.loadedQuery;
    if (!query) return { page, listFilter: { all: [], any: [], incomplete: true } };
    const viewId = typeof query.viewId === 'string' ? query.viewId.trim() || undefined : undefined;
    const keyword = typeof query.keyword === 'string' ? query.keyword.trim() || undefined : undefined;
    const view = tabList.value.find((item) => item.name === viewId)?.tab;
    const filters = describeListScope({ viewId, keyword }, view);
    return {
      page,
      viewId,
      keyword,
      filters: filters.length > 1000 ? `${filters.slice(0, 999)}…` : filters || undefined,
    };
  });
}

export function useAiMobileDetail(
  page: keyof typeof detailRoutes,
  detail: Ref<Record<string, unknown>>,
  canRead?: () => boolean
) {
  usePageSource((route) => {
    if (route.name !== detailRoutes[page]) return undefined;
    const row = detail.value;
    // 只引用当前页面已成功加载的对象，链接参数不能替代详情接口的权限判断。
    if (!row?.id || String(row.id) !== route.query.id || row.hasPermission === false || canRead?.() === false) {
      return undefined;
    }
    return { page, record: toAiReference(page, row) };
  });
}

export function useAiMobilePage() {
  const sources = new Set<PageSource>();
  provide(sourcesKey, sources);
  return (route: RouteLocationNormalizedLoaded) => Array.from(sources, (read) => read(route)).find(Boolean);
}

export interface AiMobileChatInitialPayload {
  pageContext?: AiPageContext;
  content: string;
  attachments?: AiChatAttachment[];
}

let initialPayload: AiMobileChatInitialPayload | undefined;

export function setAiMobileChatInitialPayload(payload: AiMobileChatInitialPayload): void {
  initialPayload = payload;
}

export function consumeAiMobileChatInitialPayload(): AiMobileChatInitialPayload | undefined {
  const payload = initialPayload;

  initialPayload = undefined;

  return payload;
}
