import { previewRichTextImage } from '@/api/modules';

export interface ImagePreview {
  url: string;
  failed: boolean;
}

export const imagePreviewCacheKey: InjectionKey<ReturnType<typeof createImagePreviewCache>> =
  Symbol('imagePreviewCache');

// 编辑器在一次编辑期间持有缓存。换行或撤销可能重建图片节点，预览地址要保留到退出编辑器时再释放。
export function createImagePreviewCache() {
  const previews = new Map<string, ImagePreview>();
  const files = new WeakMap<File, ImagePreview>();
  const urls = new Set<string>();
  const controller = new AbortController();
  const { signal } = controller;
  // 预览接口按审批任务鉴权，同一图片在不同审批任务下分别缓存。
  const key = (src: string, taskId?: string) => JSON.stringify([taskId, src]);

  function createUrl(image: Blob) {
    const url = URL.createObjectURL(image);
    urls.add(url);
    return url;
  }

  function fail(preview: ImagePreview) {
    if (urls.delete(preview.url)) URL.revokeObjectURL(preview.url);
    preview.url = '';
    preview.failed = true;
  }

  function local(file: File) {
    let preview = files.get(file);
    if (!preview) {
      preview = reactive({ url: '', failed: false });
      files.set(file, preview);
      try {
        preview.url = createUrl(file);
      } catch {
        preview.failed = true;
      }
    }
    return preview;
  }

  // 上传成功后节点改用服务端路径，沿用这份本地预览，避免立即下载刚上传的文件。
  function remember(file: File, src: string, taskId?: string) {
    if (signal.aborted) return;
    const preview = local(file);
    if (!preview.failed) previews.set(key(src, taskId), preview);
  }

  async function load(preview: ImagePreview, src: string, taskId?: string) {
    const imageId = /^\/rich-text\/image\/preview\/([0-9]{1,32})$/.exec(src)?.[1];
    if (!imageId) {
      preview.failed = true;
      return;
    }
    preview.failed = false;
    try {
      const image = await previewRichTextImage(imageId, signal, taskId);
      if (signal.aborted) return;
      if (image.type.startsWith('image/')) preview.url = createUrl(image);
      else preview.failed = true;
    } catch {
      if (!signal.aborted) preview.failed = true;
    }
  }

  function get(src: string, taskId?: string) {
    const id = key(src, taskId);
    let preview = previews.get(id);
    if (!preview) {
      // 先共享状态再发请求，节点重建和重复插图都能复用进行中的请求。
      preview = reactive({ url: '', failed: false });
      previews.set(id, preview);
      load(preview, src, taskId);
    }
    return preview;
  }

  function retry(src: string, taskId?: string) {
    const preview = previews.get(key(src, taskId));
    if (preview?.failed) load(preview, src, taskId);
  }

  function dispose() {
    controller.abort();
    urls.forEach((url) => URL.revokeObjectURL(url));
    urls.clear();
    previews.clear();
  }

  return { get, local, remember, retry, fail, dispose };
}
