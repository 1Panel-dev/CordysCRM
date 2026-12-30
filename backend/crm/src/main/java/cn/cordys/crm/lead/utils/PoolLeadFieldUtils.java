package cn.cordys.crm.lead.utils;

import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.crm.lead.dto.response.LeadListResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class PoolLeadFieldUtils {

    public static LinkedHashMap<String, Object> getSystemFieldMap(LeadListResponse data,
            Map<String, List<FormOptionDTO>> optionMap, Locale locale) {
        LinkedHashMap<String, Object> systemFieldMap = LeadFieldUtils.getSystemFieldMap(data, optionMap, locale);
        systemFieldMap.put("id", data.getId());
        systemFieldMap.put("reasonId", data.getReasonName());
        return systemFieldMap;
    }
}
