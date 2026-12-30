package cn.cordys.crm.system.service;

import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.dto.stage.CirculationSetting;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.dto.stage.StageConfigsResponse;
import cn.cordys.common.dto.stage.StageRollBackRequest;
import cn.cordys.common.dto.stage.Target;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.opportunity.dto.response.OpportunityStageResponse;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mockStatic;

class StageConfigAssemblerTest {

    @Test
    void keepsStageAndTargetOrderWhileLookingUpAllConfiguredFields() {
        OpportunityStageResponse first = new OpportunityStageResponse();
        first.setId("B");
        first.setRate("80");
        first.setAfootRollBack(false);
        first.setEndRollBack(true);
        first.setCirculationType("ADVANCED");
        OpportunityStageResponse second = new OpportunityStageResponse();
        second.setId("A");
        List<StageAdvancedConfig> rules = List.of(
                rule("A", "B", true, "[]"),
                rule("B", "C", false, """
                        [{"fieldId":"owner","fieldValue":["user"]}]
                        """),
                rule("B", "A", true, "[]"),
                rule("removed", "C", true, """
                        [{"fieldId":"region","fieldValue":"east"}]
                        """));
        List<FilterCondition> conditions = new ArrayList<>();
        var options = Map.of("owner", List.of(new FormOptionDTO("user", "用户")));
        StageConfigsResponse result = StageConfigAssembler.buildList(List.of(first, second), rules,
                id -> "A".equals(id) ? 2 : 0, fields -> {
                    conditions.addAll(fields);
                    return options;
                });

        assertSame(first, result.getStageConfigList().getFirst());
        assertFalse(first.getStageHasData());
        assertTrue(second.getStageHasData());
        assertFalse(result.getAfootRollBack());
        assertTrue(result.getEndRollBack());
        assertEquals("ADVANCED", result.getCirculationType());
        List<CirculationSetting> settings = result.getAdvancedConfigs();
        assertEquals(List.of("B", "A"), settings.stream().map(CirculationSetting::getOriginId).toList());
        assertEquals("opportunity", settings.getFirst().getModuleType());
        List<Target> targets = settings.getFirst().getTargets();
        assertEquals(List.of("C", "A"), targets.stream().map(Target::getTargetId).toList());
        assertFalse(targets.getFirst().getEnable());
        assertEquals("owner", targets.getFirst().getCirculationFieldValues().getFirst().getFieldId());
        assertEquals(List.of("owner", "region"), conditions.stream().map(FilterCondition::getName).sorted().toList());
        assertTrue(conditions.stream().anyMatch(condition -> List.of("user").equals(condition.getValue())));
        assertSame(options, result.getOptionMap());
    }

    @Test
    void skipsUnneededQueriesAndPreservesDefaults() {
        StageConfigsResponse empty = StageConfigAssembler.buildList(List.of(), null,
                id -> fail("没有阶段时不查询数据量"), fields -> fail("没有配置时不查询选项"));
        assertTrue(empty.getAfootRollBack());
        assertFalse(empty.getEndRollBack());
        assertNull(empty.getAdvancedConfigs());
        assertNull(empty.getOptionMap());

        StageConfigResponse stage = new StageConfigResponse();
        stage.setId("A");
        StageConfigsResponse result = StageConfigAssembler.buildList(List.of(stage),
                List.of(rule("A", "B", true, "[]")), id -> 0, fields -> fail("流转字段为空时不查询选项"));
        assertEquals(1, result.getAdvancedConfigs().size());
        assertNull(result.getOptionMap());
    }

    @Test
    void rollBackLogKeepsOriginalAndRequestedValuesSeparate() {
        StageRollBackRequest request = new StageRollBackRequest();
        request.setAfootRollBack(false);
        request.setEndRollBack(true);
        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            LogContextInfo log = StageConfigAssembler.buildRollBackLog("org", "order_stage_setting",
                    true, false, request);
            assertEquals("org", log.getResourceId());
            assertEquals("order_stage_setting", log.getResourceName());
            assertEquals(Map.of("afootRollBack", "log.enable.true", "endRollBack", "log.enable.false"),
                    log.getOriginalValue());
            assertEquals(Map.of("afootRollBack", "log.enable.false", "endRollBack", "log.enable.true"),
                    log.getModifiedValue());
        }
    }

    private static StageAdvancedConfig rule(String originId, String targetId, boolean enabled, String fields) {
        StageAdvancedConfig config = new StageAdvancedConfig();
        config.setOriginId(originId);
        config.setTargetId(targetId);
        config.setEnable(enabled);
        config.setFieldConfig(fields);
        config.setModuleType("opportunity");
        return config;
    }
}
