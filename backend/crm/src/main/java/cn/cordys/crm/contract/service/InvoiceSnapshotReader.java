package cn.cordys.crm.contract.service;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.contract.domain.ContractInvoiceSnapshot;
import cn.cordys.crm.contract.dto.request.ContractInvoiceUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractInvoiceGetResponse;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import org.apache.commons.lang3.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * 旧发票快照按当时的字段 ID 和选项回显，避免当前配置或合同改名影响历史数据。
 * 去掉 contractId 和 amount 后兼容历史数据
 */
final class InvoiceSnapshotReader {

    private InvoiceSnapshotReader() {
    }

    private record LegacyValues(String contractId, BigDecimal amount) {
    }

    static ModuleFormConfigDTO form(ContractInvoiceSnapshot snapshot) {
        ModuleFormConfigDTO config = JSON.parseObject(snapshot.getInvoiceProp(), ModuleFormConfigDTO.class);
        normalize(config);
        return config;
    }

    /**
     * 去掉 contractId 和 amount 后兼容历史数据
     */
    static ContractInvoiceGetResponse detail(ContractInvoiceSnapshot snapshot) {
        String json = snapshot.getInvoiceValue();
        ContractInvoiceGetResponse response = JSON.parseObject(json, ContractInvoiceGetResponse.class);
        if (response.getModuleFields() == null) {
            response.setModuleFields(new ArrayList<>());
        }
        if (json.contains("\"contractId\"") || json.contains("\"amount\"")) {
            ModuleFormConfigDTO config = JSON.parseObject(snapshot.getInvoiceProp(), ModuleFormConfigDTO.class);
            FieldIds ids = normalize(config);
            LegacyValues legacy = JSON.parseObject(json, LegacyValues.class);
            ids.fillMissing(response.getModuleFields(), legacy);
            if (ids.contract() != null) {
                if (response.getOptionMap() == null) {
                    response.setOptionMap(new HashMap<>());
                }
                List<FormOptionDTO> options = response.getOptionMap().remove("contractId");
                if (options == null && legacy.contractId() != null && response.getContractName() != null) {
                    options = List.of(new FormOptionDTO(legacy.contractId(), response.getContractName()));
                }
                if (options != null) {
                    response.getOptionMap().putIfAbsent(ids.contract(), options);
                }
            }
        }
        return response;
    }

    /**
     * 旧审批回退数据将配置和值放在同一个请求中，须在重新保存前一起转换。
     */
    static ContractInvoiceUpdateRequest revert(String json) {
        ContractInvoiceUpdateRequest request = JSON.parseObject(json, ContractInvoiceUpdateRequest.class);
        if (request != null) {
            if (request.getModuleFields() == null) {
                request.setModuleFields(new ArrayList<>());
            }
            normalize(request.getModuleFormConfigDTO()).fillMissing(request.getModuleFields(),
                    JSON.parseObject(json, LegacyValues.class));
        }
        return request;
    }

    private record FieldIds(String contract, String amount) {
        void fillMissing(List<BaseModuleFieldValue> values, LegacyValues legacy) {
            if (contract != null && legacy.contractId() != null
                    && values.stream().noneMatch(v -> contract.equals(v.getFieldId()))) {
                values.add(new BaseModuleFieldValue(contract, legacy.contractId()));
            }
            if (amount != null && legacy.amount() != null
                    && values.stream().noneMatch(v -> amount.equals(v.getFieldId()))) {
                values.add(new BaseModuleFieldValue(amount, legacy.amount()));
            }
        }
    }

    /**
     * 引用合同的金额也可能有 amount 业务键，只转换发票自身的两个字段。
     */
    private static FieldIds normalize(ModuleFormConfigDTO config) {
        String contract = null;
        String amount = null;
        if (config == null || config.getFields() == null) {
            return new FieldIds(null, null);
        }
        for (BaseField field : config.getFields()) {
            if (StringUtils.isBlank(field.getId()) || StringUtils.isNotBlank(field.getResourceFieldId())
                    || StringUtils.isNotBlank(field.getSubTableFieldId())) {
                continue;
            }
            if ("invoiceContract".equals(field.getInternalKey()) || "contractId".equals(field.getBusinessKey())) {
                contract = field.getId();
            } else if ("invoiceAmount".equals(field.getInternalKey()) || "amount".equals(field.getBusinessKey())) {
                amount = field.getId();
            } else {
                continue;
            }
            field.setBusinessKey(null);
            field.setDisabledProps(null);
        }
        return new FieldIds(contract, amount);
    }
}
