package cn.cordys.crm.integration.lark.service;

import cn.cordys.common.constants.ThirdDetailType;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.integration.common.request.LarkThirdConfigRequest;
import cn.cordys.crm.integration.common.service.AbstractThirdNoticeSender;
import cn.cordys.crm.integration.lark.dto.LarkSendMessageDTO;
import cn.cordys.crm.integration.lark.dto.LarkTextDTO;
import cn.cordys.crm.system.dto.MessageDetailDTO;
import cn.cordys.crm.system.notice.common.NoticeModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 飞书通知发送器。
 */
@Component
@Slf4j
public class LarkNoticeSender extends AbstractThirdNoticeSender<LarkThirdConfigRequest> {

    public LarkNoticeSender() {
        super(ThirdDetailType.LARK_SYNC, "飞书", LarkThirdConfigRequest.class);
    }

    @Override
    public void send(MessageDetailDTO messageDetailDTO, NoticeModel noticeModel) {
        try {
            String context = super.getContext(messageDetailDTO, noticeModel);
            sendToReceivers(context, noticeModel, messageDetailDTO.getOrganizationId());
            log.debug("发送飞书消息结束");
        } catch (Exception e) {
            log.error("飞书消息通知失败：{}", String.valueOf(e));
        }
    }

    public void sendLark(MessageDetailDTO clonedMessageDetail, NoticeModel clonedNoticeModel) {
        this.send(clonedMessageDetail, clonedNoticeModel);
    }

    @Override
    protected void sendMessage(String context, List<String> resourceUserIds, LarkThirdConfigRequest config) {
        for (String resourceUserId : resourceUserIds) {
            log.info("发送飞书消息，飞书用户ID：{}", resourceUserId);
            LarkSendMessageDTO larkSendMessageDTO = new LarkSendMessageDTO();
            larkSendMessageDTO.setReceive_id(resourceUserId);
            larkSendMessageDTO.setMsg_type("text");
            LarkTextDTO larkTextDTO = new LarkTextDTO();
            larkTextDTO.setText(context);
            larkSendMessageDTO.setContent(JSON.toJSONString(larkTextDTO));
            tokenService.sendLarkNoticeByToken(larkSendMessageDTO, config.getAgentId(), config.getAppSecret());
        }
    }
}
