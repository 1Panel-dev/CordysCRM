import type { CordysAxios } from '@lib/shared/api/http/Axios';
import {
  AddProductPriceUrl,
  AddProductUrl,
  BatchDeleteProductUrl,
  BatchUpdateProductPriceUrl,
  BatchUpdateProductUrl,
  CopyProductPriceUrl,
  DeleteProductPriceUrl,
  DeleteProductUrl,
  DownloadProductPriceTemplateUrl,
  DownloadProductTemplateUrl,
  DragSortProductPriceUrl,
  DragSortProductUrl,
  ExportAllProductPriceUrl,
  ExportAllProductUrl,
  ExportProductPriceUrl,
  ExportProductUrl,
  GetProductFormConfigUrl,
  GetProductListUrl,
  GetProductOptionsUrl,
  GetProductPriceFormConfigUrl,
  GetProductPriceListUrl,
  GetProductPriceStatisticUrl,
  GetProductPriceUrl,
  GetProductStatisticUrl,
  GetProductUrl,
  ImportProductPriceUrl,
  ImportProductUrl,
  PreCheckImportProductPriceUrl,
  PreCheckProductImportUrl,
  UpdateProductPriceUrl,
  UpdateProductUrl,
} from '@lib/shared/api/requrls/product';
import type {
  CommonList,
  ImportUploadParams,
  TableDraggedParams,
  TableExportParams,
  TableExportSelectedParams,
  TableQueryParams,
  TableStatisticQuery,
  TableStatisticResponse,
} from '@lib/shared/models/common';
import { BatchUpdatePoolAccountParams } from '@lib/shared/models/customer';
import type {
  AddPriceParams,
  ProductListItem,
  SaveProductParams,
  UpdatePriceParams,
  UpdateProductParams,
} from '@lib/shared/models/product';
import type { FormDesignConfigDetailParams } from '@lib/shared/models/system/module';
import { ValidateInfo } from '@lib/shared/models/system/org';

export default function useProductApi(CDR: CordysAxios) {
  // 添加产品
  function addProduct(data: SaveProductParams) {
    return CDR.post({ url: AddProductUrl, data });
  }

  // 更新产品
  function updateProduct(data: UpdateProductParams) {
    return CDR.post({ url: UpdateProductUrl, data });
  }

  // 获取产品列表
  function getProductList(data: TableQueryParams) {
    return CDR.post<CommonList<ProductListItem>>({ url: GetProductListUrl, data });
  }

  function getProductStatistic(data: TableStatisticQuery) {
    return CDR.post<TableStatisticResponse>({ url: GetProductStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 获取产品表单配置
  function getProductFormConfig() {
    return CDR.get<FormDesignConfigDetailParams>({ url: GetProductFormConfigUrl });
  }

  // 获取产品详情
  function getProduct(id: string) {
    return CDR.get<ProductListItem>({ url: `${GetProductUrl}/${id}` });
  }

  // 删除产品
  function deleteProduct(id: string) {
    return CDR.get({ url: `${DeleteProductUrl}/${id}` });
  }

  // 批量删除产品
  function batchDeleteProduct(data: (string | number)[]) {
    return CDR.post({ url: BatchDeleteProductUrl, data });
  }

  // 批量更新产品
  function batchUpdateProduct(data: BatchUpdatePoolAccountParams) {
    return CDR.post({ url: BatchUpdateProductUrl, data });
  }
  // 拖拽排序产品
  function dragSortProduct(data: TableDraggedParams) {
    return CDR.post({ url: DragSortProductUrl, data });
  }

  function preCheckImportProduct(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckProductImportUrl }, params, 'file');
  }

  function downloadProductTemplate() {
    return CDR.get(
      {
        url: DownloadProductTemplateUrl,
        responseType: 'blob',
      },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  function importProduct(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportProductUrl }, params, 'file');
  }

  // 导出所有的产品
  function exportProductAll(data: TableExportParams) {
    return CDR.post({ url: ExportAllProductUrl, data });
  }

  // 导出选择的产品
  function exportProductSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportProductUrl, data });
  }

  // 获取意向产品选项
  function getProductOptions() {
    return CDR.get<{ id: string; name: string }[]>({ url: GetProductOptionsUrl });
  }

  // 更新价格表
  function updateProductPrice(data: UpdatePriceParams) {
    return CDR.post({ url: UpdateProductPriceUrl, data });
  }

  // 批量更新价格表
  function batchUpdateProductPrice(data: BatchUpdatePoolAccountParams) {
    return CDR.post({ url: BatchUpdateProductPriceUrl, data });
  }

  // 获取价格表列表
  function getProductPriceList(data: TableQueryParams) {
    return CDR.post({ url: GetProductPriceListUrl, data });
  }

  function getProductPriceStatistic(data: TableStatisticQuery) {
    return CDR.post<TableStatisticResponse>({ url: GetProductPriceStatisticUrl, data }, { ignoreCancelToken: true });
  }

  // 添加价格表
  function addProductPrice(data: AddPriceParams) {
    return CDR.post({ url: AddProductPriceUrl, data });
  }

  // 获取价格表详情
  function getProductPrice(id: string) {
    return CDR.get<ProductListItem>({ url: `${GetProductPriceUrl}/${id}` });
  }

  // 删除价格表
  function deleteProductPrice(id: string) {
    return CDR.get({ url: `${DeleteProductPriceUrl}/${id}` });
  }

  // 获取价格表单配置
  function getProductPriceFormConfig() {
    return CDR.get<FormDesignConfigDetailParams>({ url: GetProductPriceFormConfigUrl });
  }

  // 拖拽排序价格表
  function dragSortProductPrice(data: TableDraggedParams) {
    return CDR.post({ url: DragSortProductPriceUrl, data });
  }

  // 下载价格表模板
  function downloadProductPriceTemplate() {
    return CDR.get(
      {
        url: DownloadProductPriceTemplateUrl,
        responseType: 'blob',
      },
      { isTransformResponse: false, isReturnNativeResponse: true }
    );
  }

  // 预检查导入价格表
  function preCheckImportProductPrice(params: ImportUploadParams) {
    return CDR.uploadFile<{ data: ValidateInfo }>({ url: PreCheckImportProductPriceUrl }, params, 'file');
  }

  // 导入价格表
  function importProductPrice(params: ImportUploadParams) {
    return CDR.uploadFile({ url: ImportProductPriceUrl }, params, 'file');
  }

  // 导出所有的价格表
  function exportProductPriceAll(data: TableExportParams) {
    return CDR.post({ url: ExportAllProductPriceUrl, data });
  }

  // 导出选择的价格表
  function exportProductPriceSelected(data: TableExportSelectedParams) {
    return CDR.post({ url: ExportProductPriceUrl, data });
  }

  // 复制价格表
  function copyProductPrice(id: string) {
    return CDR.get({ url: `${CopyProductPriceUrl}/${id}` });
  }

  return {
    addProduct,
    updateProduct,
    getProductList,
    getProductStatistic,
    getProductFormConfig,
    getProduct,
    deleteProduct,
    batchDeleteProduct,
    batchUpdateProduct,
    dragSortProduct,
    preCheckImportProduct,
    downloadProductTemplate,
    importProduct,
    exportProductAll,
    exportProductSelected,
    getProductOptions,
    updateProductPrice,
    getProductPriceList,
    getProductPriceStatistic,
    addProductPrice,
    getProductPrice,
    deleteProductPrice,
    getProductPriceFormConfig,
    dragSortProductPrice,
    batchUpdateProductPrice,
    downloadProductPriceTemplate,
    exportProductPriceAll,
    exportProductPriceSelected,
    preCheckImportProductPrice,
    importProductPrice,
    copyProductPrice,
  };
}
