import { useRoute, useRouter } from 'vue-router';
import { createEventHook, createSharedComposable } from '@vueuse/core';

import type { CustomFormItem } from '@lib/shared/models/customForm';

import { getCustomFormList } from '@/api/modules';
import useLocalForage from '@/hooks/useLocalForage';
import { hasPermission } from '@/utils/permission';

import { CustomFormRouteEnum } from '@/enums/routeEnum';

const legacyOrderKey = 'custom-form-list-order';

function applyFormListOrder(items: CustomFormItem[], savedOrder: string | null) {
  if (!savedOrder) return items;
  try {
    const ids = JSON.parse(savedOrder);
    if (!Array.isArray(ids)) return items;
    // 本地顺序只用于排列本次接口返回的可见表单。
    const remaining = new Map(items.map((item) => [item.id, item]));
    const ordered: CustomFormItem[] = [];
    ids.forEach((id) => {
      const item = remaining.get(id);
      if (item) {
        ordered.push(item);
        remaining.delete(id);
      }
    });
    return [...ordered, ...remaining.values()];
  } catch {
    return items;
  }
}

// 侧栏和数据页共享当前布局的表单列表，路由只保存表单 ID。
export default createSharedComposable(() => {
  const route = useRoute();
  const router = useRouter();
  const { getItem, setItem } = useLocalForage();
  const scope = ref('');
  const canCreateForm = computed(() => !!scope.value && hasPermission('CUSTOM_FORM:ADD'));
  const forms = ref<CustomFormItem[]>([]);
  const loading = ref(false);
  const loadFailed = ref(false);
  const menuOpen = ref(false);
  const defaultId = ref('');
  const configVisible = ref(false);
  const sourceId = ref<string>();
  const defaultTab = ref<'design' | 'memberPermission'>('design');
  const formUpdated = createEventHook<string>();
  const activeForm = computed(() => {
    if (route.name !== CustomFormRouteEnum.CUSTOM_FORM_INDEX) return undefined;
    const id = String(route.query.customFormId ?? route.query.templateId ?? '') || defaultId.value;
    return forms.value.find((item) => item.id === id);
  });

  let requestId = 0;

  function reset(nextScope: string) {
    requestId++;
    // 收起侧栏浮层只清空列表，切换账号或组织时才需同时关闭配置抽屉。
    if (scope.value !== nextScope) {
      configVisible.value = false;
      sourceId.value = undefined;
    }
    scope.value = nextScope;
    forms.value = [];
    defaultId.value = '';
    loading.value = false;
    loadFailed.value = false;
  }

  async function loadFormList() {
    if (!scope.value) return false;
    const current = ++requestId;
    loading.value = true;
    loadFailed.value = false;
    try {
      const [items, savedOrder] = await Promise.all([
        getCustomFormList({ cancelScope: 'custom-form-menu', ignoreCancelToken: true }),
        getItem<string>(`${legacyOrderKey}-${scope.value}`).then((order) => order ?? getItem<string>(legacyOrderKey)),
      ]);
      if (current !== requestId) return false;
      forms.value = applyFormListOrder(items, savedOrder);
      if (sourceId.value && !items.some((form) => form.id === sourceId.value && form.isAdmin)) {
        configVisible.value = false;
        sourceId.value = undefined;
      }
      if (!forms.value.some((form) => form.id === defaultId.value)) {
        defaultId.value = forms.value[0]?.id || '';
      }
      return true;
    } catch {
      if (current === requestId) {
        forms.value = [];
        loadFailed.value = true;
      }
      return false;
    } finally {
      if (current === requestId) loading.value = false;
    }
  }

  function saveOrder() {
    if (!scope.value) return;
    setItem(`${legacyOrderKey}-${scope.value}`, JSON.stringify(forms.value.map((item) => item.id)));
  }

  function selectForm(id?: string, replace = false) {
    return router.push({
      name: CustomFormRouteEnum.CUSTOM_FORM_INDEX,
      query: id ? { customFormId: id } : {},
      replace,
    });
  }

  async function openConfig(id?: string, tab: 'design' | 'memberPermission' = 'design') {
    if (id && route.name !== CustomFormRouteEnum.CUSTOM_FORM_INDEX) {
      await selectForm(id);
      if (route.name !== CustomFormRouteEnum.CUSTOM_FORM_INDEX) return;
    }
    if (id ? !forms.value.some((form) => form.id === id && form.isAdmin) : !canCreateForm.value) return;
    sourceId.value = id;
    defaultTab.value = tab;
    configVisible.value = true;
  }

  async function handleFormSaved(id: string) {
    if (!id) return;
    if (!sourceId.value) {
      sourceId.value = id;
      // 跨模块进入表单页会自动加载列表，已在表单页或仍有旧请求时主动刷新。
      if (route.name === CustomFormRouteEnum.CUSTOM_FORM_INDEX || loading.value) loadFormList();
      await selectForm(id);
      return;
    }

    const currentPath = route.fullPath;
    const refreshCurrent = id === activeForm.value?.id;
    const loaded = await loadFormList();
    if (!loaded || currentPath !== route.fullPath) return;
    if (activeForm.value?.id !== id) {
      await selectForm(id);
    } else if (refreshCurrent) {
      formUpdated.trigger(id);
    }
  }

  watch(
    () => route.name,
    (name) => {
      if (name !== CustomFormRouteEnum.CUSTOM_FORM_INDEX) configVisible.value = false;
    }
  );

  return {
    forms,
    activeForm,
    canCreateForm,
    menuOpen,
    loading,
    loadFailed,
    configVisible,
    sourceId,
    defaultTab,
    loadFormList,
    reset,
    saveOrder,
    selectForm,
    openConfig,
    handleFormSaved,
    onFormUpdated: formUpdated.on,
  };
});
