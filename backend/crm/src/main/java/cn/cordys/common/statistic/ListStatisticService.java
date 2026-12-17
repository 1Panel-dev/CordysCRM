package cn.cordys.common.statistic;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.crm.system.dto.field.FormulaField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 只允许汇总当前组织、当前表单的可读数值字段。
 */
@Service
@RequiredArgsConstructor
public class ListStatisticService {

    private final ModuleFormCacheService moduleFormCacheService;

    /**
     * 调用前须解析列表筛选和数据权限。按请求顺序还原 SQL 别名，保留无匹配数据时的空值。
     */
    public <T extends ListStatisticResponse> T aggregate(FormKey form, ListStatisticRequest request, String userId,
            String orgId, DeptDataPermissionDTO permission, ListStatisticMapper mapper, T response) {
        Result result = query(form, request, userId, orgId, permission, mapper);
        response.setAmount(result.amount().doubleValue());
        response.setAverageAmount(result.averageAmount().doubleValue());
        response.setAggregateValues(result.aggregateValues());
        return response;
    }

    /**
     * 按已解析的列表条件和权限查询，保留客户详情金额所需的十进制精度。
     */
    public Result query(FormKey form, ListStatisticRequest request, String userId, String orgId,
            DeptDataPermissionDTO permission, ListStatisticMapper mapper) {
        return query(form.getKey(), request, orgId,
                columns -> mapper.aggregateList(request, orgId, userId, permission, columns));
    }

    /**
     * 按实际表单键校验字段，由调用方按主列表的权限范围执行聚合。
     */
    public Result query(String formKey, ListStatisticRequest request, String orgId,
            Function<List<Column>, Map<String, BigDecimal>> loadRow) {
        List<Column> columns = List.of();
        if (CollectionUtils.isNotEmpty(request.getAggregateFields())) {
            List<BaseField> fields = moduleFormCacheService.getConfig(formKey, orgId).getFields();
            columns = request.getAggregateFields().stream().map(field -> resolve(formKey, fields, field)).toList();
        }
        Map<String, BigDecimal> row = loadRow.apply(columns);
        // MyBatis 对所有列均为 NULL 的聚合行可能返回 null。
        if (row == null) {
            row = Map.of();
        }
        Map<String, Map<String, BigDecimal>> values = new LinkedHashMap<>();
        for (int i = 0; i < columns.size(); i++) {
            Column column = columns.get(i);
            Map<String, BigDecimal> results = values.computeIfAbsent(column.fieldId(), key -> new LinkedHashMap<>());
            for (Method method : column.methods()) {
                results.put(method.name(), row.get("v" + i + "_" + method.name()));
            }
        }
        return new Result(row.getOrDefault("amount", BigDecimal.ZERO),
                row.getOrDefault("averageAmount", BigDecimal.ZERO), values.isEmpty() ? null : values);
    }

    public record Result(BigDecimal amount, BigDecimal averageAmount,
            Map<String, Map<String, BigDecimal>> aggregateValues) {
    }

    private Column resolve(String formKey, List<BaseField> fields, AggregateField requested) {
        String id = requested.fieldId();
        for (BaseField field : fields) {
            if (!Boolean.TRUE.equals(field.getReadable()) || StringUtils.isNotBlank(field.getResourceFieldId())
                    || StringUtils.isNotBlank(field.getSubTableFieldId())) {
                continue;
            }
            BusinessModuleField business = BusinessModuleField.ofKey(field.getInternalKey());
            if (business != null) {
                if (!formKey.equals(business.getFormKey())
                        || !(id.equals(field.getId()) || id.equals(business.getBusinessKey()))) {
                    continue;
                }
                // 合同、订单的内置金额是没有公式结果格式的数值列。
                String column = switch (business) {
                    case OPPORTUNITY_AMOUNT, QUOTATION_TOTAL_AMOUNT, CONTRACT_TOTAL_AMOUNT, ORDER_TOTAL_AMOUNT -> "amount";
                    case OPPORTUNITY_POSSIBLE -> "possible";
                    case PRODUCT_PRICE -> "price";
                    case CONTRACT_PAYMENT_RECORD_AMOUNT -> "record_amount";
                    case INVOICE_AMOUNT -> "amount";
                    case INVOICE_TAX_RATE -> "tax_rate";
                    default -> throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
                };
                return new Column(id, column, requested.methods());
            }
            if (id.equals(field.getId()) && !field.hasBusinessKey() && isNumeric(field)) {
                return new Column(id, null, requested.methods());
            }
        }
        throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
    }

    private boolean isNumeric(BaseField field) {
        return field instanceof InputNumberField || field instanceof StatisticField
                || field instanceof FormulaField formula && "number".equalsIgnoreCase(formula.getFormulaResultFormat());
    }
}
