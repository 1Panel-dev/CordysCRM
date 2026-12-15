import { useRouter } from 'vue-router';

import { downloadOrder } from '@/api/modules';

import { FullPageEnum } from '@/enums/routeEnum';

export async function checkOrderDownload(id: string) {
  try {
    await downloadOrder(id, { checkOnly: true });
    return true;
  } catch {
    // 请求拦截器已在当前页面提示无权限或请求失败。
    return false;
  }
}

export default function useOrderDownload() {
  const router = useRouter();

  return async function handleDownload(id: string) {
    if (!(await checkOrderDownload(id))) return;
    const target = { name: FullPageEnum.FULL_PAGE_EXPORT_ORDER, query: { id } };
    // 等待预检后浏览器可能拦截新窗口，此时在当前页面继续下载。
    if (!window.open(router.resolve(target).href, '_blank')) {
      await router.push(target);
    }
  };
}
