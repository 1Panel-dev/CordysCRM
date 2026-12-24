package cn.cordys.crm.integration.dingtalk.service;

import cn.cordys.common.constants.ThirdDetailType;
import cn.cordys.crm.integration.common.request.DingTalkThirdConfigRequest;
import cn.cordys.crm.integration.common.service.AbstractThirdNoticeSender;
import cn.cordys.crm.integration.dingtalk.dto.DingTalkMsgDTO;
import cn.cordys.crm.integration.dingtalk.dto.DingTalkSendDTO;
import cn.cordys.crm.integration.dingtalk.dto.DingTalkTextDTO;
import cn.cordys.crm.system.dto.MessageDetailDTO;
import cn.cordys.crm.system.notice.common.NoticeModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 钉钉通知发送器。
 */
@Component
@Slf4j
public class DingTalkNoticeSender extends AbstractThirdNoticeSender<DingTalkThirdConfigRequest> {

    public DingTalkNoticeSender() {
        super(ThirdDetailType.DINGTALK_SYNC, "钉钉", DingTalkThirdConfigRequest.class);
    }

    @Override
    public void send(MessageDetailDTO messageDetailDTO, NoticeModel noticeModel) {
        String context = super.getContext(messageDetailDTO, noticeModel);
        try {
            sendToReceivers(context, noticeModel, messageDetailDTO.getOrganizationId());
            log.debug("发送钉钉消息结束");
        } catch (Exception e) {
            log.error("钉钉消息通知失败：{}", String.valueOf(e));
        }
    }

    public void sendDingTalk(MessageDetailDTO clonedMessageDetail, NoticeModel clonedNoticeModel) {
        this.send(clonedMessageDetail, clonedNoticeModel);
    }

    @Override
    protected void sendMessage(String context, List<String> resourceUserIds, DingTalkThirdConfigRequest config) {
        DingTalkSendDTO dingTalkSendDTO = new DingTalkSendDTO();
        String result = String.join(",", resourceUserIds);
        dingTalkSendDTO.setUserid_list(result);
        dingTalkSendDTO.setTo_all_user("false");
        dingTalkSendDTO.setAgent_id(config.getAppId());
        dingTalkSendDTO.setMsg(new DingTalkMsgDTO());
        dingTalkSendDTO.getMsg().setText(new DingTalkTextDTO(context));
        dingTalkSendDTO.getMsg().setMsgtype("text");

        tokenService.sendDingNoticeByToken(dingTalkSendDTO, config.getAgentId(), config.getAppSecret());
    }
}
