package cn.cordys.crm.home.service;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.home.constants.HomeStatisticPeriod;
import cn.cordys.crm.home.dto.request.HomeOppStatisticSearchWrapperRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticBaseSearchRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import cn.cordys.crm.opportunity.constants.OpportunityStageScenario;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HomeStatisticServiceTest {

    @ParameterizedTest
    @EnumSource(HomeStatisticPeriod.class)
    void periodsIncludeTheLastMillisecondWithoutOverlapping(HomeStatisticPeriod period) {
        var search = new HomeStatisticSearchRequest();
        search.setPeriod(period.name());
        var wrapper = new HomeStatisticSearchWrapperRequest(search, null, "org", "reader");
        LocalDate today = LocalDate.now();
        LocalDate lastDay = switch (period) {
        case TODAY -> today;
        case THIS_WEEK -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        case THIS_MONTH -> today.with(TemporalAdjusters.lastDayOfMonth());
        case THIS_YEAR -> today.with(TemporalAdjusters.lastDayOfYear());
        };

        assertEquals(lastDay.atTime(LocalTime.MAX).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                wrapper.getEndTime());
        assertEquals(wrapper.getStartTime() - 1, wrapper.getPeriodEndTime());
        assertTrue(wrapper.getPeriodStartTime() < wrapper.getPeriodEndTime());

        search.setStartTime(1234L);
        search.setEndTime(5678L);
        assertEquals(1234L, wrapper.getStartTime());
        assertEquals(5678L, wrapper.getEndTime());
    }

    @Test
    void opportunityCountAndAmountShareScopeWithDistinctResultTypes() {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        configuration.addMapper(ExtOpportunityMapper.class);
        String namespace = ExtOpportunityMapper.class.getName();
        var count = configuration.getMappedStatement(namespace + ".selectOpportunityCount");
        var amount = configuration.getMappedStatement(namespace + ".selectOpportunityAmount");
        assertEquals(Long.class, count.getResultMaps().getFirst().getType());
        assertEquals(BigDecimal.class, amount.getResultMaps().getFirst().getType());

        var search = new HomeStatisticSearchRequest();
        search.setPeriod(HomeStatisticPeriod.THIS_YEAR.name());
        search.setTimeField(HomeStatisticBaseSearchRequest.TimeFieldEnum.CREATE_TIME.name());
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        var request = new HomeOppStatisticSearchWrapperRequest(search, scope, "org", "reader");
        request.setStageScenario(OpportunityStageScenario.SUCCESS.name());
        var parameters = Map.of("request", request);
        String countSql = count.getBoundSql(parameters).getSql().replaceAll("\\s+", "");
        String amountSql = amount.getBoundSql(parameters).getSql().replaceAll("\\s+", "");
        assertTrue(countSql.startsWith("selectcount(*)fromopportunity"));
        assertTrue(countSql.contains("c.organization_id=?"));
        assertTrue(countSql.contains("rate=100"));
        assertTrue(countSql.contains("c.create_time>=?andc.create_time<=?"));
        assertTrue(countSql.contains("c.owner=?"));
        assertEquals(countSql.replace("count(*)", "sum(c.amount)"), amountSql);
    }

    @Test
    @Timeout(15)
    void amountKeepsCentsInJsonAndPeriodComparisonWhileCountRemainsLong() {
        var mapper = mock(ExtOpportunityMapper.class);
        var service = new HomeStatisticService();
        ReflectionTestUtils.setField(service, "extOpportunityMapper", mapper);
        when(mapper.selectOpportunityCount(any())).thenAnswer(call -> {
            HomeStatisticSearchWrapperRequest query = call.getArgument(0);
            return query.getStaticRequest().getStartTime() == null ? 3L : 2L;
        });
        when(mapper.selectOpportunityAmount(any())).thenAnswer(call -> {
            HomeStatisticSearchWrapperRequest query = call.getArgument(0);
            if (HomeStatisticPeriod.TODAY.name().equals(query.getStaticRequest().getPeriod())) {
                return null;
            }
            return query.getStaticRequest().getStartTime() == null
                    ? new BigDecimal("1000.85") : new BigDecimal("1000.00");
        });
        var search = new HomeStatisticBaseSearchRequest();
        search.setPriorPeriodEnable(true);

        var result = service.getOpportunityStatistic(search, null, new DeptDataPermissionDTO(), "org", "reader");

        assertEquals(3L, result.getThisYearOpportunity().getValue());
        assertEquals(50.0, result.getThisYearOpportunity().getPriorPeriodCompareRate());
        assertEquals(new BigDecimal("1000.85"), result.getThisYearOpportunityAmount().getValue());
        assertEquals(0.085, result.getThisYearOpportunityAmount().getPriorPeriodCompareRate());
        assertEquals(BigDecimal.ZERO, result.getTodayOpportunityAmount().getValue());
        assertNull(result.getTodayOpportunityAmount().getPriorPeriodCompareRate());
        var json = JSON.parseToMap(JSON.toJSONString(result));
        var amount = (Map<?, ?>) json.get("thisYearOpportunityAmount");
        assertEquals(new BigDecimal("1000.85"), amount.get("value"));
        assertEquals(0.085, ((Number) amount.get("priorPeriodCompareRate")).doubleValue());
    }
}
