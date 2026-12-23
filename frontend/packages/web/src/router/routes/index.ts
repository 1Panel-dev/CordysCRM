import type { RouteRecordNormalized } from 'vue-router';

const modules = import.meta.glob('./modules/*.ts', { eager: true });

function formatModules(_modules: any, result: RouteRecordNormalized[]) {
  Object.keys(_modules).forEach((key) => {
    const defaultModule = _modules[key].default;
    if (!defaultModule) return;
    const moduleList = Array.isArray(defaultModule) ? [...defaultModule] : [defaultModule];
    result.push(...moduleList);
  });
  return result;
}

// 首页关闭时，登录默认进入首个有权限的路由。保留助手、线索的注册顺序，避免改名影响落地页。
const { './modules/agent.ts': agent, './modules/lead.ts': lead, ...others } = modules;
const appRoutes: RouteRecordNormalized[] = formatModules({ agent, lead, ...others }, []);

export default appRoutes;
