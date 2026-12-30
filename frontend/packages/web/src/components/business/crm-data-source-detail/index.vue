<template>
  <slot />
  <component
    :is="layer.component"
    v-for="layer in sourceLayers"
    :key="layer.key"
    v-bind="layer.props"
    v-on="layer.events"
  />
  <CrmFormCreateDrawer
    v-if="editor"
    v-model:visible="editing"
    :form-key="editor.form"
    :source-id="editor.item.id"
    :custom-form-id="editor.props.customFormId"
    need-init-detail
    @saved="handleSaved()"
    @review="handleReview"
  />
  <CrmFreezeModal
    v-if="freeze && freeze.layer.item.poolId"
    v-model:show="freezing"
    :type="freeze.type"
    :resource-id="freeze.layer.item.id"
    :resource-name="freeze.layer.item.name"
    :resource-type="freeze.layer.form === Form.LEAD_POOL ? 'lead' : 'customer'"
    :pool-id="freeze.layer.item.poolId"
    @success="handleFrozen"
  />
</template>

<script setup lang="ts">
  import { useRoute } from 'vue-router';
  import { useMessage } from 'naive-ui';

  import { FormDesignKeyEnum as Form } from '@lib/shared/enums/formDesignEnum';
  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { LeadPoolItem } from '@lib/shared/models/system/module';

  import type { DataSourceItem } from '@/components/business/crm-data-source-link/values';

  import { getOpenSeaOptions, getPoolOptions } from '@/api/modules';
  import useApprovalResourceAction from '@/hooks/useApprovalResourceAction';
  import { detailHostKey, type SourceOrigin, type TabLayer } from '@/hooks/useDataSourceDetail';

  import getSourceDrawer, { type DrawerConfig } from './config';
  import type { Component } from 'vue';

  const CrmFormCreateDrawer = defineAsyncComponent(
    () => import('@/components/business/crm-form-create-drawer/index.vue')
  );
  const CrmFreezeModal = defineAsyncComponent(() => import('@/components/business/crm-freeze-modal/index.vue'));

  interface Layer {
    key: string; // 抽屉唯一标识
    item: DataSourceItem; // 点击的数据源记录
    form: Form; // 表单类型
    component: Component; // 详情组件
    props: Record<string, any>; // 传给详情组件的参数
    events: Record<string, (visible: boolean) => void>; // 监听详情组件的事件
    origin: SourceOrigin; // 从哪里跳转过来的
    changed: boolean; // 数据是否发生过变化
  }

  const route = useRoute();
  const { t } = useI18n();
  const message = useMessage();
  // 两种入口按打开顺序共同记录在 layers 中，最后一项是最上层的抽屉。
  const layers = shallowReactive<(Layer | TabLayer)[]>([]);
  // 模板只渲染数据源抽屉。页签抽屉由原列表渲染，保留它的权限、编辑及刷新事件。
  const sourceLayers = computed(() => layers.filter((layer): layer is Layer => 'component' in layer));
  const editor = shallowRef<Layer>();
  const editing = ref(false);
  const freeze = shallowRef<{ layer: Layer; type: 'freeze' | 'unfreeze' }>();
  const freezing = ref(false);
  const { reviewByFormResult } = useApprovalResourceAction({
    formKey: computed(() => editor.value?.item.type || ''),
  });

  // 切换路由、关闭抽屉或发起新跳转时递增序号，避免较早的异步请求完成后重新弹出详情。
  let request = 0;
  function reset() {
    request += 1;
    layers.length = 0;
    editor.value = undefined;
    freeze.value = undefined;
    editing.value = false;
    freezing.value = false;
  }
  watch(() => route.path, reset);
  watch(editing, (value) => {
    if (!value) editor.value = undefined;
  });
  watch(freezing, (value) => {
    if (!value) freeze.value = undefined;
  });
  onBeforeUnmount(reset);

  // 先一次性移除下标 index 及其后的所有层，避免关闭页签抽屉时触发的注销回调重复处理。
  function closeFrom(index: number, closingTab?: TabLayer) {
    if (index < 0 || index >= layers.length) return;
    request += 1;
    const closed = layers.splice(index);
    // 回退后要显示的详情是被移除的第一层的来源，避免刷新即将销毁的中间详情。
    const [{ origin }] = closed;
    // 数据源抽屉随数组移除而卸载。页签抽屉从上往下关闭，跳过列表正在自行关闭或切换的抽屉。
    closed.reverse().forEach((layer) => {
      if ('close' in layer && layer !== closingTab) layer.close();
    });
    if (closed.some((layer) => 'changed' in layer && layer.changed)) origin.refreshDetail?.();
  }

  function handleSaved(layer = editor.value) {
    if (!layer) return;
    // 联系人详情在进入编辑时已关闭，保存后可直接刷新上层详情。
    if (!layers.includes(layer)) {
      layer.origin.refreshDetail?.();
      return;
    }
    layer.changed = true;
    layer.props.refreshId = (layer.props.refreshId ?? 0) + 1;
  }

  function handleReview(result: { id: string }) {
    const layer = editor.value;
    reviewByFormResult(result, { onSuccess: () => handleSaved(layer) });
  }

  function handleFrozen() {
    if (!freeze.value) return;
    const { layer, type } = freeze.value;
    layer.changed = true;
    // 线索池按列表行的 frozen 切换操作，公海客户通过刷新详情读取冻结状态。
    if (layer.form === Form.LEAD_POOL) {
      layer.props.detail.frozen = type === 'freeze';
    } else {
      layer.props.refreshDetailKey = (layer.props.refreshDetailKey ?? 0) + 1;
    }
  }

  // 数据源字段和关联页签共用此判断。返回 true 表示已找到目标，调用方无需再开抽屉。
  function returnToOpenLayer(key: string) {
    const current = layers.findIndex((layer) => layer.key === key);
    // 业务页面打开的初始详情由第一层的 origin 标识，初始详情本身不在 layers 中。
    if (current < 0 && layers[0]?.origin.key !== key) return false;

    // 例如客户 A → 合同 B（页签）→ 产品 C（数据源），layers 为 [B, C]。
    // 回到 B 时从下标 1 开始只关闭 C。回到 A 时 current 为 -1，从下标 0 开始关闭 C 和 B。
    closeFrom(current + 1);
    return true;
  }

  function createDrawerProps(item: DataSourceItem, form: Form, config: DrawerConfig) {
    const model = config.model ?? 'visible';
    const param = config.param ?? 'sourceId';
    // 部分抽屉接收整行 detail，先传入基础信息，详情加载后由 scope.loaded 补充状态。
    const props = reactive<Record<string, any>>({
      [param]: param === 'detail' ? { id: item.id, name: item.name } : item.id,
      [model]: false,
    });
    if (form === Form.CUSTOM_FORM) {
      props.customFormId = item.type;
    }
    return { model, props };
  }

  // 公海客户和线索池的字段可见性由所属池决定，找不到对应池时不能打开详情。
  function getPoolProps(pools: LeadPoolItem[], poolId?: string) {
    const pool = pools.find((entry) => String(entry.id) === poolId);
    if (!pool) {
      message.warning(t('common.noPermission'));
      return undefined;
    }
    return {
      poolId,
      hiddenColumns: pool.fieldConfigs.filter((field) => !field.enable).map((field) => field.fieldId),
    };
  }

  function bindLayerEvents(layer: Layer, config: DrawerConfig, model: string) {
    // 保存、删除等事件只标记变化，关闭时由 closeFrom 统一刷新上层详情。
    config.events.forEach((event) => {
      layer.events[event] = () => {
        layer.changed = true;
      };
    });
    layer.events[`update:${model}`] = (visible) => {
      if (visible) return;
      // 部分详情先关闭再发出删除事件，等同步事件处理完成后再销毁。
      nextTick(() => closeFrom(layers.indexOf(layer)));
    };

    if (config.edit) {
      layer.events.edit = () => {
        editor.value = layer;
        editing.value = true;
        if (layer.form === Form.CONTACT) closeFrom(layers.indexOf(layer));
      };
    }
    if (layer.props.poolId) {
      (['freeze', 'unfreeze'] as const).forEach((type) => {
        layer.events[type] = () => {
          freeze.value = { layer, type };
          freezing.value = true;
        };
      });
    }
  }

  async function open(item: DataSourceItem, origin: SourceOrigin) {
    // 找到要打开的组件
    const target = getSourceDrawer(item);
    if (!target || editing.value || freezing.value) return;

    const { form, config, key } = target;
    // 指向当前记录时保持原样，指向已打开的详情时直接回退，只有新目标才需要加载组件。
    if (origin.key === key || returnToOpenLayer(key)) return;

    // 组装组件参数
    const token = ++request;
    const { model, props } = createDrawerProps(item, form, config);
    try {
      if (form === Form.CUSTOMER_OPEN_SEA || form === Form.LEAD_POOL) {
        const pools = await (form === Form.LEAD_POOL ? getPoolOptions() : getOpenSeaOptions());
        if (request !== token) return;
        const poolProps = getPoolProps(pools, item.poolId);
        if (!poolProps) return;
        Object.assign(props, poolProps);
      }

      // 加载组件并绑定事件
      const { default: component } = await config.load();
      if (request !== token) return;

      const layer: Layer = { key, component, props, events: {}, item, form, origin, changed: false };
      bindLayerEvents(layer, config, model);
      layers.push(layer);
      // 订单、报价单等详情在可见性变化时才初始化审批权限。
      await nextTick();
      props[model] = true;
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  provide(detailHostKey, {
    open,
    returnTo: returnToOpenLayer,
    registerTab(layer) {
      // 页签已打开新详情，之前尚未加载完的数据源抽屉不能再弹到它上面。
      request += 1;
      layers.push(layer);
      // 列表主动关闭或切换记录时，只清理登记及其上层，不再回写列表的可见状态。
      return () => closeFrom(layers.indexOf(layer), layer);
    },
    scope(key) {
      // 只给本组件打开的数据源抽屉补充详情状态，页签抽屉的数据仍由业务列表维护。
      const layer = sourceLayers.value.find((entry) => entry.key === key);
      if (!layer) return undefined;
      return {
        loaded(detail) {
          if (layer.props.detail) {
            Object.assign(layer.props.detail, { frozen: detail.frozen, transitionType: detail.transitionType });
          }
        },
      };
    },
  });
</script>
