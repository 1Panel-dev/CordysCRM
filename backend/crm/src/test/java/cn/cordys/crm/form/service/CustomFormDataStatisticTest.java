package cn.cordys.crm.form.service;

import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.crm.form.domain.CustomFormRoleKey;
import cn.cordys.crm.form.dto.request.CustomFormDataStatisticRequest;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CustomFormDataStatisticTest {

    private static final List<Column> COLUMNS = List.of(new Column("number", null, Set.of(Method.SUM)));

    @Test
    void restrictsAllViewToOwnedRowsAndValidatesFieldsAgainstCurrentForm() {
        var service = spy(new CustomFormDataService());
        doReturn(CustomFormRoleKey.MANAGE_OWN).when(service).getDataScope("form", "user", "org");
        var field = new InputNumberField();
        field.setId("number");
        field.setReadable(true);
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(field));
        var cache = mock(ModuleFormCacheService.class);
        when(cache.getConfig("form", "org")).thenReturn(config);
        var mapper = mock(ExtCustomFormDataMapper.class);
        ReflectionTestUtils.setField(service, "listStatisticService", new ListStatisticService(cache));
        ReflectionTestUtils.setField(service, "extCustomFormDataMapper", mapper);
        var request = new CustomFormDataStatisticRequest();
        request.setCustomFormId("form");
        request.setViewId(InternalUserView.ALL.name());
        request.setAggregateFields(List.of(new AggregateField("another-form-field", Set.of(Method.SUM))));
        assertThrows(GenericException.class, () -> service.searchStatistic(request, "user", "org"));
        verifyNoInteractions(mapper);

        request.setAggregateFields(List.of(new AggregateField("number", Set.of(Method.SUM))));
        when(mapper.aggregateList(request, "org", "user", true, null, COLUMNS))
                .thenReturn(Map.of("v0_SUM", BigDecimal.TEN));
        var result = service.searchStatistic(request, "user", "org");
        assertEquals(Map.of("number", Map.of("SUM", BigDecimal.TEN)), result.getAggregateValues());

        // 已固定关联范围的详情允许读取其他负责人的关联行，但仍须校验目标表单。
        var forms = mock(CustomFormService.class);
        ReflectionTestUtils.setField(service, "customFormService", forms);
        request.setViewId(null);
        when(mapper.aggregateList(request, "org", "user", false, null, COLUMNS))
                .thenReturn(Map.of("v0_SUM", BigDecimal.ONE));
        var related = service.searchStatistic(request, "user", "org", true);
        verify(forms).checkRelatedReadForm("form", "org");
        assertEquals(Map.of("number", Map.of("SUM", BigDecimal.ONE)), related.getAggregateValues());
    }

    @Test
    void aggregateSqlKeepsFormAndDepartmentScopeAndExcludesSubRows() throws Exception {
        var config = new Configuration();
        for (var mapper : List.of(CommonMapper.class, ExtCustomFormDataMapper.class)) {
            String path = mapper.getName().replace('.', '/') + ".xml";
            try (var xml = mapper.getClassLoader().getResourceAsStream(path)) {
                new XMLMapperBuilder(xml, config, path, config.getSqlFragments()).parse();
            }
        }
        var request = new CustomFormDataStatisticRequest();
        request.setCustomFormId("form");
        request.setKeyword("keyword");
        var relation = new FilterDBCondition();
        relation.setName("agreement-field");
        relation.setOperator("EQUALS");
        relation.setValue("current-agreement");
        request.setFilters(List.of(relation));
        var method = ExtCustomFormDataMapper.class.getMethod("aggregateList", CustomFormDataStatisticRequest.class,
                String.class, String.class, boolean.class, List.class, List.class);
        var resolver = new ParamNameResolver(config, method);
        var statement = config.getMappedStatement(ExtCustomFormDataMapper.class.getName() + ".aggregateList");
        var args = new Object[] { request, "org", "user", false, List.of("dept"), COLUMNS };
        String sql = statement.getBoundSql(resolver.getNamedParams(args)).getSql().replaceAll("\\s+", " ");
        CCJSqlParserUtil.parse(sql);
        assertTrue(sql.contains("d.custom_form_id = ?") && sql.contains("d.name like"));
        assertTrue(sql.contains("filter_0.field_id = ?") && sql.contains("filter_0.field_value = ?"));
        assertTrue(sql.contains("data_scope_owner.department_id in") && sql.contains("SUM(v0) AS v0_SUM"));
        assertTrue(sql.contains("FROM custom_form_data_field f") && sql.contains("f.row_id IS NULL"));
        assertFalse(sql.contains("d.amount") || sql.contains("order by") || sql.contains("limit"));

        args[4] = List.of();
        assertTrue(statement.getBoundSql(resolver.getNamedParams(args)).getSql().contains("and 1 = 0"));
    }
}
