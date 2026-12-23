import { useMessage } from 'naive-ui';
import { isEqual } from 'lodash-es';
import localforage from 'localforage';

import { useI18n } from '@lib/shared/hooks/useI18n';
import { getGenerateId } from '@lib/shared/method';
import type { ExportTableColumnItem } from '@lib/shared/models/common';

import { useAppStore, useUserStore } from '@/store';

import type { Ref } from 'vue';

interface ExportConfig {
  id: string;
  name: string;
  keys: string[];
}

interface ExportCache {
  configs: ExportConfig[];
  lastId?: string;
}

const ALL_FIELDS = 'all';

export default function useExportFieldCache(
  props: { type: string; customFormId?: string },
  show: Ref<boolean>,
  columns: Ref<ExportTableColumnItem[]>
) {
  const { t } = useI18n();
  const message = useMessage();
  const appStore = useAppStore();
  const userStore = useUserStore();
  const storageKey = computed(() => {
    const formId = props.type === 'customForm' ? props.customFormId : '';
    return `crm-export-configs:${appStore.orgId}:${userStore.userInfo.id}:${props.type}:${formId}`;
  });

  const cache = shallowRef<ExportCache>({ configs: [] }); // 	当前模块所有已保存的配置
  const busy = ref(false); // 读取、保存配置时的加载状态
  const activeId = ref(ALL_FIELDS);
  const current = computed(() => cache.value.configs.find((item) => item.id === activeId.value));
  const byKey = computed(() => new Map(columns.value.map((item) => [item.key, item])));
  const availableKeys = (keys: string[]) => keys.filter((key) => byKey.value.has(key));
  const allKeys = computed(() => Array.from(byKey.value.keys()));
  const baseline = computed(() => (current.value ? availableKeys(current.value.keys) : allKeys.value)); // 当前配置原本应该选中的字段

  // 临时调整只影响本次导出，字段名称和权限始终以当前可导出列表为准。
  const draft = ref<string[]>();
  const selectedList = computed({
    get: () => (draft.value ?? baseline.value).flatMap((key) => byKey.value.get(key) ?? []),
    set: (items: ExportTableColumnItem[]) => {
      draft.value = items.map((item) => item.key);
    },
  });
  const selectedKeys = computed(() => selectedList.value.map((item) => item.key));
  const modified = computed(() => !isEqual(selectedKeys.value, baseline.value)); // 是否修改过当前配置的字段选择

  function select(id = ALL_FIELDS) {
    activeId.value = cache.value.configs.some((item) => item.id === id) ? id : ALL_FIELDS;
    draft.value = undefined;
  }

  const options = computed(() => [
    { value: ALL_FIELDS, label: t('exportConfig.all') },
    ...cache.value.configs.map(({ id, name }) => ({ value: id, label: name })),
  ]);

  async function read(key: string): Promise<ExportCache> {
    return (await localforage.getItem<ExportCache>(key)) ?? { configs: [] };
  }

  watch(
    [show, storageKey],
    async ([visible, key], _, onCleanup) => {
      if (!visible) return;
      let cancelled = false;
      onCleanup(() => {
        cancelled = true;
      });
      busy.value = true;
      cache.value = { configs: [] };
      select();
      try {
        const data = await read(key);
        if (!cancelled) {
          cache.value = data;
          select(data.lastId);
        }
      } catch (error) {
        // eslint-disable-next-line no-console
        console.log(error);
      } finally {
        if (!cancelled) busy.value = false;
      }
    },
    { immediate: true }
  );

  async function save(action: 'create' | 'rename' | 'update' | 'delete', name = '') {
    const key = storageKey.value;
    const id = action === 'create' ? getGenerateId() : activeId.value;
    const keys = selectedKeys.value;
    busy.value = true;
    try {
      const data = await read(key);
      const target = data.configs.find((item) => item.id === id);
      if (action !== 'create' && !target) {
        cache.value = data;
        select();
        return t('exportConfig.missing');
      }
      // 检查名称是否重复，创建和重命名时都需要检查
      if (
        name &&
        (name === t('exportConfig.all') || data.configs.some((item) => item.id !== id && item.name === name))
      ) {
        return t('exportConfig.duplicate');
      }
      if (action === 'create') {
        data.configs.push({ id, name, keys });
      } else if (action === 'delete') {
        data.configs = data.configs.filter((item) => item.id !== id);
        if (data.lastId === id) delete data.lastId;
      } else if (target) {
        if (action === 'rename') target.name = name;
        else target.keys = keys;
      }
      await localforage.setItem(key, data);
      if (key === storageKey.value) {
        cache.value = data;
        select(id);
      }
      message.success(t(action === 'delete' ? 'common.deleteSuccess' : 'common.saveSuccess'));
      return '';
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
      return null;
    } finally {
      busy.value = false;
    }
  }

  // 提交时固定资源和配置，成功后只更新使用记录，不保存临时字段。
  async function recordExport(key: string, id: string) {
    try {
      const data = await read(key);
      const index = data.configs.findIndex((item) => item.id === id);
      if (index >= 0) data.configs.unshift(...data.configs.splice(index, 1));
      data.lastId = index >= 0 || id === ALL_FIELDS ? id : undefined;
      await localforage.setItem(key, data);
    } catch (error) {
      // eslint-disable-next-line no-console
      console.log(error);
    }
  }

  const config = reactive({
    activeId,
    current,
    options,
    modified,
    fieldCount: computed(() => selectedList.value.length),
    busy,
    select,
    save,
  });

  return { config, selectedList, storageKey, recordExport };
}

export type ExportConfigState = ReturnType<typeof useExportFieldCache>['config'];
