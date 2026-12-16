package cn.cordys.crm.contract.service;

import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordUpdateRequest;
import cn.cordys.crm.contract.dto.request.ContractUpdateRequest;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.crm.contract.mapper.ExtContractPaymentRecordMapper;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.follow.dto.request.FollowUpPlanUpdateRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordUpdateRequest;
import cn.cordys.crm.follow.mapper.ExtFollowUpPlanMapper;
import cn.cordys.crm.follow.mapper.ExtFollowUpRecordMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DateClearFieldsTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void clearStatementsOnlyTouchOneDateById() {
        var config = new Configuration();
        config.addMapper(CommonMapper.class);
        config.addMapper(ExtCustomerMapper.class);
        config.addMapper(ExtContractMapper.class);
        config.addMapper(ExtContractPaymentRecordMapper.class);
        config.addMapper(ExtFollowUpPlanMapper.class);
        config.addMapper(ExtFollowUpRecordMapper.class);
        Map.of(ExtContractMapper.class.getName() + ".clearStartTime", "contract SET start_time",
                ExtContractMapper.class.getName() + ".clearEndTime", "contract SET end_time",
                ExtContractPaymentRecordMapper.class.getName() + ".clearRecordEndTime",
                "contract_payment_record SET record_end_time",
                ExtFollowUpPlanMapper.class.getName() + ".clearEstimatedTime", "follow_up_plan SET estimated_time",
                ExtFollowUpRecordMapper.class.getName() + ".clearFollowTime", "follow_up_record SET follow_time")
                .forEach((statement, target) -> {
                    var sql = config.getMappedStatement(statement).getBoundSql(Map.of("id", "one")).getSql();
                    assertEquals("UPDATE " + target + " = NULL WHERE id = ?", sql.replaceAll("\\s+", " ").trim());
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", """
            {"startTime":null,"endTime":"","recordEndTime":null,"estimatedTime":"","followTime":null}
            """, """
            {"clearFields":["name"],"startTime":null,"endTime":null}
            """})
    void partialUpdatesDoNotClearDates(String json) {
        var contract = mapper.readValue(json, ContractUpdateRequest.class);
        assertFalse(contract.shouldClearStartTime());
        assertFalse(contract.shouldClearEndTime());
        assertFalse(mapper.readValue(json, ContractPaymentRecordUpdateRequest.class).shouldClearRecordEndTime());
        assertFalse(mapper.readValue(json, FollowUpPlanUpdateRequest.class).shouldClearEstimatedTime());
        assertFalse(mapper.readValue(json, FollowUpRecordUpdateRequest.class).shouldClearFollowTime());
    }

    @Test
    void onlyNamedEmptyDatesAreCleared() {
        var contract = mapper.readValue("""
                {"clearFields":["startTime"],"startTime":"","endTime":null}
                """, ContractUpdateRequest.class);
        assertTrue(contract.shouldClearStartTime());
        assertFalse(contract.shouldClearEndTime());
        contract = mapper.readValue("""
                {"clearFields":["startTime","endTime"],"startTime":123,"endTime":null}
                """, ContractUpdateRequest.class);
        assertFalse(contract.shouldClearStartTime());
        assertTrue(contract.shouldClearEndTime());
        String json = """
                {"clearFields":["recordEndTime","estimatedTime","followTime"]}
                """;
        assertTrue(mapper.readValue(json, ContractPaymentRecordUpdateRequest.class).shouldClearRecordEndTime());
        assertTrue(mapper.readValue(json, FollowUpPlanUpdateRequest.class).shouldClearEstimatedTime());
        assertTrue(mapper.readValue(json, FollowUpRecordUpdateRequest.class).shouldClearFollowTime());
    }
}
