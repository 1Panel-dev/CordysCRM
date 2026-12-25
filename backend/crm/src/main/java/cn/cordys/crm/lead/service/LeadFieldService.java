package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.service.BaseResourceFieldService;
import cn.cordys.crm.lead.domain.LeadField;
import cn.cordys.crm.lead.domain.LeadFieldBlob;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * @author jianxing
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class LeadFieldService extends BaseResourceFieldService<LeadField, LeadFieldBlob> {
    @Resource
    private BaseMapper<LeadField> leadFieldMapper;
    @Resource
    private BaseMapper<LeadFieldBlob> leadFieldBlobMapper;
    @Resource
    private ExtLeadMapper extLeadMapper;

    @Override
    protected String getFormKey() {
        return FormKey.CLUE.getKey();
    }

    @Override
    protected BaseMapper<LeadField> getResourceFieldMapper() {
        return leadFieldMapper;
    }

    @Override
    protected BaseMapper<LeadFieldBlob> getResourceFieldBlobMapper() {
        return leadFieldBlobMapper;
    }

    @Override
    protected void checkUnique(BaseModuleFieldValue fieldValue, BaseField field, String excludeResourceId) {
        if (extLeadMapper.checkFieldValueRepeat(fieldValue, excludeResourceId)) {
            throw OperationFailure.DUPLICATE_VALUE.exception("common.field_value.repeat", field.getName());
        }
    }
}
