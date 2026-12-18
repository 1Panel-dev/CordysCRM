import { nextTick } from 'vue';

import { Canvg } from 'canvg';
import html2canvas from 'html2canvas-pro';
import JSPDF from 'jspdf';

const A4_WIDTH = 595;
const A4_HEIGHT = 842;
const HEADER_HEIGHT = 16;
const FOOTER_HEIGHT = 24;
const PAGE_HEIGHT = A4_HEIGHT - FOOTER_HEIGHT - HEADER_HEIGHT;
const PDF_WIDTH = A4_WIDTH - 32; // 左右分别 16px 间距
const CONTAINER_WIDTH = 1190;
export const SCALE_RATIO = window.devicePixelRatio * 1.5;
const PAGE_CONTENT_HEIGHT = Math.floor((PAGE_HEIGHT * CONTAINER_WIDTH) / PDF_WIDTH);

/**
 * 替换svg为base64
 */
async function inlineSvgUseElements(container: HTMLElement) {
  const useElements = container.querySelectorAll('use');
  useElements.forEach((useElement) => {
    const href = useElement.getAttribute('xlink:href') || useElement.getAttribute('href');
    if (href) {
      const symbolId = href.substring(1);
      const symbol = document.getElementById(symbolId);
      if (symbol) {
        const svgElement = useElement.closest('svg');
        if (svgElement) {
          svgElement.innerHTML = symbol.innerHTML;
        }
      }
    }
  });
}

/**
 * 将svg转换为base64
 */
async function convertSvgToBase64(svgElement: SVGSVGElement) {
  const canvas = document.createElement('canvas');
  const ctx = canvas.getContext('2d');
  const svgString = new XMLSerializer().serializeToString(svgElement);
  if (ctx) {
    const v = Canvg.fromString(ctx, svgString);
    canvas.width = svgElement.clientWidth;
    canvas.height = svgElement.clientHeight;
    await v.render();
  }
  return canvas.toDataURL('image/png');
}

/**
 * 替换svg为base64
 */
export async function replaceSvgWithBase64(container: HTMLElement) {
  await inlineSvgUseElements(container);
  const svgElements = container.querySelectorAll('.c-icon');
  await Promise.all(
    Array.from(svgElements, async (svgElement) => {
      const img = new Image();
      img.src = await convertSvgToBase64(svgElement as SVGSVGElement);
      img.width = svgElement.clientWidth;
      img.height = svgElement.clientHeight;
      img.style.marginRight = '8px';
      svgElement.parentNode?.replaceChild(img, svgElement);
    })
  );
}

const RICH_TEXT_IMAGE_SELECTOR = '[data-rich-text-image] img';
const RICH_TEXT_CONTENT_SELECTOR = '.crm-rich-text-content';
const IMAGE_LOAD_TIMEOUT = 15000;

async function waitForRichTextImages(container: HTMLElement) {
  let timeout: number | undefined;
  let observer: MutationObserver | undefined;
  const previewsReady = new Promise<void>((resolve) => {
    const check = () => {
      if (!container.querySelector('[data-rich-text-image-loading]')) resolve();
    };
    observer = new MutationObserver(check);
    observer.observe(container, { subtree: true, childList: true, attributes: true });
    check();
  });

  try {
    await Promise.race([
      previewsReady.then(() =>
        Promise.allSettled(
          Array.from(container.querySelectorAll<HTMLImageElement>(RICH_TEXT_IMAGE_SELECTOR), (image) => image.decode())
        )
      ),
      new Promise<void>((resolve) => {
        timeout = window.setTimeout(resolve, IMAGE_LOAD_TIMEOUT);
      }),
    ]);
    await nextTick();
  } finally {
    observer?.disconnect();
    window.clearTimeout(timeout);
  }
}

function fitRichTextImages(container: HTMLElement) {
  const resizedFrames = new Map<HTMLElement, string>();
  container.querySelectorAll<HTMLImageElement>(RICH_TEXT_IMAGE_SELECTOR).forEach((image) => {
    const frame = image.closest<HTMLElement>('.crm-rich-text-image-frame');
    const { width, height } = image.getBoundingClientRect();
    if (frame && height > PAGE_CONTENT_HEIGHT - 2) {
      resizedFrames.set(frame, frame.style.width);
      frame.style.width = `${(width * (PAGE_CONTENT_HEIGHT - 2)) / height}px`;
    }
  });
  return () => {
    resizedFrames.forEach((width, frame) => {
      frame.style.width = width;
    });
  };
}

function getTextLineRanges(container: HTMLElement, containerTop: number) {
  const ranges: { top: number; bottom: number }[] = [];
  const range = container.ownerDocument.createRange();
  // 字段名称、分组标题等文字位于富文本编辑器外，也需要参与分页。
  const walker = container.ownerDocument.createTreeWalker(container, NodeFilter.SHOW_TEXT);
  let node = walker.nextNode();
  while (node) {
    if (node.parentElement && node.textContent?.trim()) {
      const style = getComputedStyle(node.parentElement);
      if (style.visibility === 'visible') {
        const lineHeight = Number.parseFloat(style.lineHeight);
        const isRichText = node.parentElement.closest(RICH_TEXT_CONTENT_SELECTOR);
        range.selectNodeContents(node);
        // 同一个文本节点可能自动换成多行，分别保护每一行。
        Array.from(range.getClientRects()).forEach((rect) => {
          if (rect.width <= 0 || rect.height <= 0) return;
          const top = rect.top - containerTop;
          const bottom = rect.bottom - containerTop;
          // 单倍行距下字体框可能互相重叠，使用行高中相邻两行的分界。
          if (isRichText && lineHeight > 0 && lineHeight < rect.height) {
            const inset = (rect.height - lineHeight) / 2;
            ranges.push({ top: Math.round(top + inset), bottom: Math.round(bottom - inset) });
          } else {
            ranges.push({ top: Math.floor(top), bottom: Math.ceil(bottom) });
          }
        });
      }
    }
    node = walker.nextNode();
  }
  return ranges;
}

function getPageRanges(container: HTMLElement) {
  const containerTop = container.getBoundingClientRect().top;
  const toVerticalRange = ({ top, bottom }: DOMRect) => ({
    top: Math.floor(top - containerTop),
    bottom: Math.ceil(bottom - containerTop),
  });
  const images = Array.from(container.querySelectorAll(RICH_TEXT_IMAGE_SELECTOR), (image) =>
    toVerticalRange(image.getBoundingClientRect())
  ).sort((a, b) => b.top - a.top);
  const content = [...images, ...getTextLineRanges(container, containerTop)].sort((a, b) => b.top - a.top);
  const findBreak = (pageLimit: number, ranges: typeof images) =>
    ranges.reduce((bottom, range) => (range.top < bottom && range.bottom > bottom ? range.top : bottom), pageLimit);
  const totalHeight = container.scrollHeight;
  const pages: { top: number; height: number }[] = [];
  let top = 0;

  while (top < totalHeight) {
    const pageLimit = Math.min(top + PAGE_CONTENT_HEIGHT, totalHeight);
    let bottom = findBreak(pageLimit, content);
    // 极紧的行距可能使文字范围重叠到整页，此时仍优先保留完整图片。
    if (bottom <= top) bottom = findBreak(pageLimit, images);
    if (bottom <= top) bottom = pageLimit;
    pages.push({ top, height: bottom - top });
    top = bottom;
  }
  return pages;
}

export default async function exportPDF(
  name: string,
  contentId: string,
  doneCallback?: () => void,
  beforeSave?: () => Promise<void>
) {
  const element = document.getElementById(contentId);
  if (!element) return;

  await Promise.all([replaceSvgWithBase64(element), waitForRichTextImages(element), element.ownerDocument.fonts.ready]);
  const restoreImageSizes = fitRichTextImages(element);
  const pdf = new JSPDF({ unit: 'pt', format: 'a4', orientation: 'p' });
  pdf.setFontSize(10);

  try {
    const pages = getPageRanges(element);
    for (let index = 0; index < pages.length; index++) {
      const page = pages[index];
      // 逐页截图，将画布大小限制在一页内，并保留页尾留白。
      // eslint-disable-next-line no-await-in-loop
      const canvas = await html2canvas(element, {
        x: 0,
        y: page.top,
        width: CONTAINER_WIDTH,
        height: page.height,
        backgroundColor: '#f9f9fe',
        scale: SCALE_RATIO,
      });
      if (index > 0) pdf.addPage();
      pdf.addImage(
        canvas.toDataURL('image/jpeg', 1),
        'JPEG',
        16,
        16,
        PDF_WIDTH,
        (page.height * PDF_WIDTH) / CONTAINER_WIDTH
      );
      pdf.text(
        `${index + 1} / ${pages.length}`,
        pdf.internal.pageSize.width / 2 - 10,
        pdf.internal.pageSize.height - 4
      );
      canvas.width = 0;
      canvas.height = 0;
    }
  } finally {
    restoreImageSizes();
  }

  if (beforeSave) await beforeSave();
  pdf.save(`${name}.pdf`);
  nextTick(() => {
    doneCallback?.();
  });
}
