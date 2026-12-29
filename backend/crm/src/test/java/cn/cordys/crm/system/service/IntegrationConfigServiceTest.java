package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.schedule.ScheduleService;
import cn.cordys.crm.integration.common.dto.ThirdConfigBaseDTO;
import cn.cordys.crm.integration.common.request.DeThirdConfigRequest;
import cn.cordys.crm.integration.common.request.WecomThirdConfigRequest;
import cn.cordys.crm.integration.sso.service.TokenService;
import cn.cordys.crm.system.domain.OrganizationConfig;
import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigDetailMapper;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class IntegrationConfigServiceTest {
    private final IntegrationConfigService service = new IntegrationConfigService();
    private final TokenService tokenService = mock(TokenService.class);
    private final ExtOrganizationConfigMapper configMapper = mock(ExtOrganizationConfigMapper.class);
    private final ExtOrganizationConfigDetailMapper detailMapper = mock(ExtOrganizationConfigDetailMapper.class);
    private final BaseMapper<OrganizationConfig> configBaseMapper = mock(BaseMapper.class);
    private final BaseMapper<OrganizationConfigDetail> detailBaseMapper = mock(BaseMapper.class);
    private final ScheduleService scheduleService = mock(ScheduleService.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "tokenService", tokenService);
        ReflectionTestUtils.setField(service, "extOrganizationConfigMapper", configMapper);
        ReflectionTestUtils.setField(service, "extOrganizationConfigDetailMapper", detailMapper);
        ReflectionTestUtils.setField(service, "organizationConfigBaseMapper", configBaseMapper);
        ReflectionTestUtils.setField(service, "organizationConfigDetailBaseMapper", detailBaseMapper);
        ReflectionTestUtils.setField(service, "scheduleService", scheduleService);
    }

    @Test
    void unsupportedPlatformCannotBeSavedTestedOrSelectedForSync() {
        ThirdConfigBaseDTO<Object> request = new ThirdConfigBaseDTO<>();
        request.setType("UNSUPPORTED");
        request.setConfig(Map.of());

        assertThrows(GenericException.class, () -> service.editThirdConfig(request, "org-id", "user-id"));
        assertThrows(GenericException.class, () -> service.switchThirdPartySetting(request.getType(), "org-id"));
        assertFalse(service.testConnection(request));
        verifyNoInteractions(tokenService, configMapper, detailMapper, configBaseMapper, detailBaseMapper,
                scheduleService);
    }

    @Test
    void unsupportedSyncResourceIsIgnoredWithoutChangingStoredConfiguration() {
        OrganizationConfig config = new OrganizationConfig();
        config.setSyncResource("UNSUPPORTED");
        config.setSync(true);
        when(configMapper.getOrganizationConfig("org-id", "THIRD")).thenReturn(config);

        assertNull(service.getLatestSyncResource("org-id"));
        assertTrue(service.getOrgSyncConfig("org-id").isEmpty());
        assertEquals("UNSUPPORTED", config.getSyncResource());
        assertTrue(config.isSync());
        verifyNoInteractions(detailMapper, configBaseMapper, detailBaseMapper, scheduleService);
    }

    @Test
    void onlyRegisteredPlatformTypesCanReadConfigurationDetails() {
        OrganizationConfig config = new OrganizationConfig();
        config.setId("config-id");
        when(configMapper.getOrganizationConfig("org-id", "THIRD")).thenReturn(config);
        OrganizationConfigDetail detail = new OrganizationConfigDetail();
        detail.setType("DE_BOARD");
        detail.setContent("{\"config\":{}}".getBytes(StandardCharsets.UTF_8));
        when(detailMapper.getOrganizationConfigDetails("config-id", null)).thenReturn(List.of(detail));

        assertNull(service.getThirdConfigForPublic("BOARD", "org-id").getConfig());
        assertEquals("DE", service.getThirdConfigForPublic("DE", "org-id").getType());
    }

    @ParameterizedTest
    @CsvSource({ "true, true", "false, true", "true, false" })
    void organizationSyncConfigReturnsOnlyActivePlatformSummary(boolean enabled, boolean verified) {
        OrganizationConfig config = new OrganizationConfig();
        config.setId("config-id");
        config.setSyncResource("DINGTALK");
        when(configMapper.getOrganizationConfig("org-id", "THIRD")).thenReturn(config);

        OrganizationConfigDetail detail = new OrganizationConfigDetail();
        detail.setEnable(enabled);
        detail.setContent(("{\"verify\":" + verified + "}").getBytes(StandardCharsets.UTF_8));
        when(detailMapper.getOrgConfigDetailByType("config-id", null, List.of("DINGTALK_SYNC")))
                .thenReturn(List.of(detail));

        var summary = service.getOrgSyncConfig("org-id").getFirst();

        assertEquals("DINGTALK", summary.getType());
        assertEquals(verified, summary.getVerify());
        assertEquals(Map.of("startEnable", enabled), summary.getConfig());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void dataEaseConnectionTestDoesNotSaveConfiguration(boolean connected) {
        DeThirdConfigRequest config = new DeThirdConfigRequest();
        config.setRedirectUrl("https://dataease.example");
        config.setDeBoardEnable(false);
        ThirdConfigBaseDTO<DeThirdConfigRequest> request = new ThirdConfigBaseDTO<>();
        request.setType("DE");
        request.setVerify(false);
        request.setConfig(config);
        when(tokenService.pingDeUrl(config.getRedirectUrl())).thenReturn(connected);

        assertEquals(connected, service.testConnection(request));

        verify(tokenService).pingDeUrl(config.getRedirectUrl());
        verifyNoInteractions(configMapper, detailMapper, configBaseMapper, detailBaseMapper, scheduleService);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void weComConnectionTestChecksAgentWithoutSavingConfiguration(boolean available) {
        WecomThirdConfigRequest config = new WecomThirdConfigRequest();
        config.setCorpId("synthetic-corp");
        config.setAgentId("synthetic-agent");
        config.setAppSecret("synthetic-secret");
        ThirdConfigBaseDTO<WecomThirdConfigRequest> request = new ThirdConfigBaseDTO<>();
        request.setType("WECOM");
        request.setConfig(config);
        when(tokenService.getAssessToken(config.getCorpId(), config.getAppSecret())).thenReturn("synthetic-token");
        when(tokenService.checkWeComAgentAvailable("synthetic-token", config.getAgentId())).thenReturn(available);

        assertEquals(available, service.testConnection(request));

        verify(tokenService).getAssessToken(config.getCorpId(), config.getAppSecret());
        verify(tokenService).checkWeComAgentAvailable("synthetic-token", config.getAgentId());
        verifyNoInteractions(configMapper, detailMapper, configBaseMapper, detailBaseMapper, scheduleService);
    }
}
