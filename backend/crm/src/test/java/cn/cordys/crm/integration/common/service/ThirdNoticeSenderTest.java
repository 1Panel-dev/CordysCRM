package cn.cordys.crm.integration.common.service;

import cn.cordys.common.constants.ThirdDetailType;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.integration.dingtalk.dto.DingTalkSendDTO;
import cn.cordys.crm.integration.dingtalk.service.DingTalkNoticeSender;
import cn.cordys.crm.integration.lark.dto.LarkSendMessageDTO;
import cn.cordys.crm.integration.lark.dto.LarkTextDTO;
import cn.cordys.crm.integration.lark.service.LarkNoticeSender;
import cn.cordys.crm.integration.sso.service.TokenService;
import cn.cordys.crm.integration.wecom.dto.WeComSendDTO;
import cn.cordys.crm.integration.wecom.service.WeComNoticeSender;
import cn.cordys.crm.system.domain.OrganizationConfig;
import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.MessageDetailDTO;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigDetailMapper;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigMapper;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.notice.common.NoticeModel;
import cn.cordys.crm.system.notice.common.Receiver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ThirdNoticeSenderTest {

    private final ExtUserMapper users = mock(ExtUserMapper.class);
    private final ExtOrganizationConfigMapper configs = mock(ExtOrganizationConfigMapper.class);
    private final ExtOrganizationConfigDetailMapper details = mock(ExtOrganizationConfigDetailMapper.class);
    private final TokenService tokens = mock(TokenService.class);
    private final MessageDetailDTO message = new MessageDetailDTO();
    private final NoticeModel notice = NoticeModel.builder()
            .operator("operator")
            .excludeSelf(true)
            .receivers(List.of(new Receiver("operator", "user"), new Receiver("a", "user"),
                    new Receiver("a", "role"), new Receiver("b", "user"), new Receiver("outside", "user")))
            .paramMap(Map.of("name", "客户甲", "resourceId", "customer-1", "baseUrl", "https://crm.example"))
            .build();

    @BeforeEach
    void setUp() {
        message.setOrganizationId("org");
        message.setFormType("CUSTOMER");
        message.setTemplate("更新 ${name}");
        var members = List.of("operator", "a", "b").stream().map(id -> {
            User user = new User();
            user.setId(id);
            return user;
        }).toList();
        when(users.getOrgUserByUserIds("org", List.of("operator", "a", "b", "outside"))).thenReturn(members);
    }

    @Test
    void dingTalkUsesLegacyFieldsAndSendsOnceToDistinctRecipients() {
        configure(ThirdDetailType.DINGTALK_SYNC, Map.of("appId", "app", "agentId", "agent", "appSecret", "key"));

        send(new DingTalkNoticeSender());

        verify(users).getOrgUserResourceIds(List.of("a", "b"), "org");
        var payload = ArgumentCaptor.forClass(DingTalkSendDTO.class);
        verify(tokens).sendDingNoticeByToken(payload.capture(), eq("agent"), eq("key"));
        assertEquals("r1,r2", payload.getValue().getUserid_list());
        assertEquals("false", payload.getValue().getTo_all_user());
        assertEquals("app", payload.getValue().getAgent_id());
        assertEquals("更新 客户甲", payload.getValue().getMsg().getText().getContent());
    }

    @Test
    void weComUsesNestedConfigAndLinksCustomerName() {
        configure(ThirdDetailType.WECOM_SYNC,
                Map.of("config", Map.of("agentId", "42", "corpId", "corp", "appSecret", "key")));

        send(new WeComNoticeSender());

        var payload = ArgumentCaptor.forClass(WeComSendDTO.class);
        verify(tokens).sendNoticeByToken(payload.capture(), eq("corp"), eq("key"));
        assertEquals("r1|r2", payload.getValue().getTouser());
        assertEquals(42, payload.getValue().getAgentid());
        assertEquals("更新 <a href=\"https://crm.example/#/account/index?id=customer-1\">客户甲</a>",
                payload.getValue().getText().getContent());
    }

    @Test
    void larkSendsOneTextMessagePerSyncedUser() {
        configure(ThirdDetailType.LARK_SYNC, Map.of("config", Map.of("agentId", "agent", "appSecret", "key")));

        send(new LarkNoticeSender());

        var payload = ArgumentCaptor.forClass(LarkSendMessageDTO.class);
        verify(tokens, times(2)).sendLarkNoticeByToken(payload.capture(), eq("agent"), eq("key"));
        var sent = payload.getAllValues();
        assertEquals(List.of("r1", "r2"), sent.stream().map(LarkSendMessageDTO::getReceive_id).toList());
        for (var item : sent) {
            assertEquals("text", item.getMsg_type());
            assertEquals("更新 客户甲", JSON.parseObject(item.getContent(), LarkTextDTO.class).getText());
        }
    }

    @Test
    void skipsConfigurationAndSendingWhenNoUsersAreSynced() {
        send(new DingTalkNoticeSender());

        verify(users).getOrgUserResourceIds(List.of("a", "b"), "org");
        verifyNoInteractions(configs, details, tokens);
    }

    @Test
    void skipsSendingWhenChannelConfigIsMissing() {
        configure(ThirdDetailType.LARK_SYNC, Map.of("config", Map.of("agentId", "agent", "appSecret", "key")));

        send(new WeComNoticeSender());

        verify(details).getOrgConfigDetailByIdAndType("config-id", "WECOM_SYNC");
        verifyNoInteractions(tokens);
    }

    private void configure(ThirdDetailType type, Map<String, ?> content) {
        when(users.getOrgUserResourceIds(List.of("a", "b"), "org")).thenReturn(List.of("r1", "r2"));
        OrganizationConfig config = new OrganizationConfig();
        config.setId("config-id");
        when(configs.getOrganizationConfig("org", "THIRD")).thenReturn(config);
        OrganizationConfigDetail detail = new OrganizationConfigDetail();
        detail.setContent(JSON.toJSONBytes(content));
        when(details.getOrgConfigDetailByIdAndType("config-id", type.name())).thenReturn(detail);
    }

    private void send(AbstractThirdNoticeSender<?> sender) {
        ReflectionTestUtils.setField(sender, "extUserMapper", users);
        ReflectionTestUtils.setField(sender, "extOrganizationConfigMapper", configs);
        ReflectionTestUtils.setField(sender, "extOrganizationConfigDetailMapper", details);
        ReflectionTestUtils.setField(sender, "tokenService", tokens);
        sender.send(message, notice);
    }
}
