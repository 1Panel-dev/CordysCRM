package cn.cordys.crm.integration.common.service;

import cn.cordys.common.constants.ThirdDetailType;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.integration.common.dto.ThirdConfigBaseDTO;
import cn.cordys.crm.integration.sso.service.TokenService;
import cn.cordys.crm.system.constants.OrganizationConfigConstants;
import cn.cordys.crm.system.domain.OrganizationConfig;
import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigDetailMapper;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigMapper;
import cn.cordys.crm.system.notice.common.NoticeModel;
import cn.cordys.crm.system.notice.common.Receiver;
import cn.cordys.crm.system.notice.sender.AbstractNoticeSender;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;

import java.util.List;
import java.util.Optional;

/**
 * 第三方通知共用组织内收件人筛选和配置读取，各渠道自行构造并发送消息。
 *
 * @param <T> 渠道对应的配置类型
 */
@Slf4j
public abstract class AbstractThirdNoticeSender<T> extends AbstractNoticeSender {

    private final ThirdDetailType detailType;
    private final String channel;
    private final Class<T> configClass;

    @Resource
    protected TokenService tokenService;
    @Resource
    private ExtOrganizationConfigMapper extOrganizationConfigMapper;
    @Resource
    private ExtOrganizationConfigDetailMapper extOrganizationConfigDetailMapper;

    protected AbstractThirdNoticeSender(ThirdDetailType detailType, String channel, Class<T> configClass) {
        this.detailType = detailType;
        this.channel = channel;
        this.configClass = configClass;
    }

    /**
     * 调用方须先通过 getContext 筛选组织成员并渲染正文。收件人未同步或配置缺失时跳过发送，
     * 解析和发送异常交由调用方按渠道处理。
     */
    protected void sendToReceivers(String context, NoticeModel noticeModel, String organizationId) {
        List<Receiver> receivers = getReceivers(noticeModel.getReceivers(), noticeModel.isExcludeSelf(),
                noticeModel.getOperator());
        if (CollectionUtils.isEmpty(receivers)) {
            return;
        }
        List<String> userIds = receivers.stream().map(Receiver::getUserId).distinct().toList();
        List<String> resourceUserIds = getResourceUserIds(userIds, organizationId);
        if (CollectionUtils.isEmpty(resourceUserIds)) {
            log.warn("没有同步{}用户，无法发送消息", channel);
            return;
        }
        OrganizationConfig organizationConfig = extOrganizationConfigMapper
                .getOrganizationConfig(organizationId, OrganizationConfigConstants.ConfigType.THIRD.name());
        if (organizationConfig == null) {
            log.warn("没有配置{}信息，无法发送消息", channel);
            return;
        }
        OrganizationConfigDetail detail = extOrganizationConfigDetailMapper
                .getOrgConfigDetailByIdAndType(organizationConfig.getId(), detailType.name());
        if (detail == null || detail.getContent() == null) {
            log.warn("没有配置{}通知信息，无法发送消息", channel);
            return;
        }

        // 旧版配置直接保存渠道字段，新版统一放在 config 下。
        String content = new String(detail.getContent());
        ThirdConfigBaseDTO<?> dto = JSON.parseObject(content, ThirdConfigBaseDTO.class);
        T config = Optional.ofNullable(dto.getConfig())
                .map(value -> JSON.MAPPER.convertValue(value, configClass))
                .orElseGet(() -> JSON.parseObject(content, configClass));
        sendMessage(context, resourceUserIds, config);
    }

    /**
     * 仅向已同步的渠道账号发送消息，由渠道决定批量发送或逐人发送。
     */
    protected abstract void sendMessage(String context, List<String> resourceUserIds, T config);
}
