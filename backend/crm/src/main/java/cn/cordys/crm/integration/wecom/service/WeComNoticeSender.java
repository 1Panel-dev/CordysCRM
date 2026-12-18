package cn.cordys.crm.integration.wecom.service;

import cn.cordys.common.constants.ThirdDetailType;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.integration.common.dto.ThirdConfigBaseDTO;
import cn.cordys.crm.integration.common.request.WecomThirdConfigRequest;
import cn.cordys.crm.integration.sso.service.TokenService;
import cn.cordys.crm.integration.wecom.dto.Text;
import cn.cordys.crm.integration.wecom.dto.WeComSendDTO;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.OrganizationConfigConstants;
import cn.cordys.crm.system.domain.OrganizationConfig;
import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import cn.cordys.crm.system.dto.MessageDetailDTO;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigDetailMapper;
import cn.cordys.crm.system.mapper.ExtOrganizationConfigMapper;
import cn.cordys.crm.system.notice.common.NoticeModel;
import cn.cordys.crm.system.notice.common.Receiver;
import cn.cordys.crm.system.notice.sender.AbstractNoticeSender;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Component
@Slf4j
public class WeComNoticeSender extends AbstractNoticeSender {

    @Resource
    private TokenService tokenService;
    @Resource
    private ExtOrganizationConfigMapper extOrganizationConfigMapper;
    @Resource
    private ExtOrganizationConfigDetailMapper extOrganizationConfigDetailMapper;

    @Value("${server.port:}")
    private String serverPort;

    @Override
    public void send(MessageDetailDTO messageDetailDTO, NoticeModel noticeModel) {
        try {
            String context = super.getContext(messageDetailDTO, noticeModel);
            context = wrapResourceNameWithLink(context, messageDetailDTO, noticeModel);
            sendWeCom(context, noticeModel, messageDetailDTO.getOrganizationId());
            log.debug("发送企业微信结束");
        } catch (Exception e) {
            log.error("企业微信消息通知失败：{}", String.valueOf(e));
        }
    }

    public void sendWeCom(MessageDetailDTO clonedMessageDetail, NoticeModel clonedNoticeModel) {
        this.send(clonedMessageDetail, clonedNoticeModel);
    }

    private void sendWeCom(String context, NoticeModel noticeModel, String organizationId) {
        List<Receiver> receivers = super.getReceivers(noticeModel.getReceivers(), noticeModel.isExcludeSelf(),
                noticeModel.getOperator());
        if (CollectionUtils.isEmpty(receivers)) {
            return;
        }
        List<String> userIds = receivers.stream()
                .map(Receiver::getUserId)
                .distinct()
                .toList();
        //查询同步过的resourceId，这里已经确定是否同步了企业微信，没同步，消息无法发送
        List<String> resourceUserIds = super.getResourceUserIds(userIds, organizationId);
        if (CollectionUtils.isEmpty(resourceUserIds)) {
            log.warn("没有同步企业微信用户，无法发送消息");
            return;
        }
        //查询三方配置
        OrganizationConfig organizationConfig = extOrganizationConfigMapper
                .getOrganizationConfig(organizationId, OrganizationConfigConstants.ConfigType.THIRD.name());
        if (organizationConfig == null) {
            log.warn("没有配置企业微信信息，无法发送消息");
            return;
        }
        //获取企业微信通知的配置数据
        OrganizationConfigDetail orgConfigDetailByIdAndType = extOrganizationConfigDetailMapper
                .getOrgConfigDetailByIdAndType(organizationConfig.getId(), ThirdDetailType.WECOM_SYNC.toString());
        if (orgConfigDetailByIdAndType == null || orgConfigDetailByIdAndType.getContent() == null) {
            log.warn("没有配置企业微信通知信息，无法发送消息");
            return;
        }
        var thirdConfigurationDTO = JSON.parseObject(
                new String(orgConfigDetailByIdAndType.getContent()), ThirdConfigBaseDTO.class);
        WecomThirdConfigRequest wecomThirdConfigRequest = new WecomThirdConfigRequest();
        if (thirdConfigurationDTO.getConfig() == null) {
            wecomThirdConfigRequest = JSON.parseObject(new String(orgConfigDetailByIdAndType.getContent()),
                    WecomThirdConfigRequest.class);
        } else {
            wecomThirdConfigRequest = JSON.MAPPER.convertValue(thirdConfigurationDTO.getConfig(),
                    WecomThirdConfigRequest.class);
        }

        //构建企业微信消息
        WeComSendDTO weComSendDTO = new WeComSendDTO();
        String result = String.join("|", resourceUserIds);
        weComSendDTO.setTouser(result);
        weComSendDTO.setAgentid(Integer.parseInt(wecomThirdConfigRequest.getAgentId()));
        weComSendDTO.setText(new Text(context));
        weComSendDTO.setMsgtype("text");

        tokenService.sendNoticeByToken(weComSendDTO, wecomThirdConfigRequest.getCorpId(),
                wecomThirdConfigRequest.getAppSecret());
    }

    private static final String BASE_URL_PARAM = "baseUrl";

    private String wrapResourceNameWithLink(String context, MessageDetailDTO messageDetailDTO, NoticeModel noticeModel) {
        Map<String, Object> paramMap = noticeModel.getParamMap();
        if (StringUtils.isBlank(context) || paramMap == null || context.contains("<a ")) {
            return context;
        }
        Object nameObj = paramMap.get("name");
        if (nameObj == null) {
            return context;
        }
        String name = nameObj.toString();
        if (StringUtils.isBlank(name)) {
            return context;
        }
        int index = context.indexOf(name);
        if (index < 0) {
            return context;
        }
        String url = buildDetailUrl(messageDetailDTO, paramMap);
        if (StringUtils.isBlank(url)) {
            return context;
        }
        String link = "<a href=\"" + url + "\">" + name + "</a>";
        return context.substring(0, index) + link + context.substring(index + name.length());
    }

    private String buildDetailUrl(MessageDetailDTO messageDetailDTO, Map<String, Object> paramMap) {
        Object resourceIdObj = paramMap.get("resourceId");
        if (resourceIdObj == null || StringUtils.isBlank(resourceIdObj.toString())) {
            return null;
        }
        Object baseUrlObj = paramMap.get(BASE_URL_PARAM);
        if (baseUrlObj == null || StringUtils.isBlank(baseUrlObj.toString())) {
            return null;
        }
        String formType = StringUtils.defaultIfBlank(messageDetailDTO.getFormType(), messageDetailDTO.getTaskType());
        String baseUrl = appendServerPortIfMissing(Strings.CS.removeEnd(baseUrlObj.toString().trim(), "/"));
        if (Strings.CI.equals(formType, "APPROVAL")) {
            Object resourceTypeObj = paramMap.get("resourceType");
            String resourceType = resourceTypeObj == null ? null : resourceTypeObj.toString();
            String todoType = resolveApprovalTodoType(messageDetailDTO.getEvent());
            if (todoType != null) {
                return baseUrl + "/#/workbench?todoType=" + todoType
                        + (StringUtils.isBlank(resourceType) ? "" : "&resourceType=" + resourceType);
            }
            formType = resourceType;
        }
        if (StringUtils.isBlank(formType)) {
            return null;
        }
        String type = formType.toUpperCase();
        DetailRoute route = DETAIL_ROUTES.get(type);
        if (route != null) {
            return baseUrl + "/#/" + route.path() + "?" + route.idParam() + "=" + resourceIdObj;
        }
        if (Strings.CS.equals(type, "APPROVAL")) {
            return null;
        }
        return baseUrl + "/#/customForm/index?customFormId=" + formType + "&id=" + resourceIdObj;
    }


    private String resolveApprovalTodoType(String event) {
        if (Strings.CI.equals(event, NotificationConstants.Event.APPROVAL_TODO)) {
            return "pending";
        }
        if (Strings.CI.equals(event, NotificationConstants.Event.APPROVAL_COMMENT_MENTIONED)) {
            return "mentioned";
        }
        if (Strings.CI.equals(event, NotificationConstants.Event.APPROVAL_CC)) {
            return "copied";
        }
        return null;
    }

    private static final Pattern IPV4_PATTERN = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");

    private String appendServerPortIfMissing(String baseUrl) {
        if (StringUtils.isBlank(serverPort)) {
            return baseUrl;
        }
        URI uri;
        try {
            uri = URI.create(baseUrl);
        } catch (IllegalArgumentException ignored) {
            return baseUrl;
        }
        if (uri.getPort() != -1) {
            return baseUrl;
        }
        if (!isIpAddress(uri.getHost())) {
            return baseUrl;
        }
        return baseUrl + ":" + serverPort.trim();
    }

    private boolean isIpAddress(String host) {
        if (StringUtils.isBlank(host)) {
            return false;
        }
        String normalized = host.replace("[", "").replace("]", "");
        return IPV4_PATTERN.matcher(normalized).matches() || normalized.contains(":");
    }

    private record DetailRoute(String path, String idParam) {
    }

    /**
     * 表单类型到前端详情路由的映射：path 为前端哈希路由路径，idParam 为详情页读取的记录id参数名。
     */
    private static final Map<String, DetailRoute> DETAIL_ROUTES = new HashMap<>();

    static {
        DETAIL_ROUTES.put("CUSTOMER", new DetailRoute("account/index", "id"));
        DETAIL_ROUTES.put("CUSTOMER_CONTACT", new DetailRoute("account/contact", "id"));

        DETAIL_ROUTES.put("OPPORTUNITY", new DetailRoute("opportunity/opt", "id"));
        DETAIL_ROUTES.put("OPPORTUNITY_QUOTATION", new DetailRoute("opportunity/quotation", "id"));

        DETAIL_ROUTES.put("CLUE", new DetailRoute("lead/index", "id"));
        DETAIL_ROUTES.put("ORDER", new DetailRoute("order/index", "id"));
        DETAIL_ROUTES.put("CONTRACT_INVOICE", new DetailRoute("contract/contractInvoice", "id"));

        DETAIL_ROUTES.put("CONTRACT", new DetailRoute("contract/index", "id"));
        DETAIL_ROUTES.put("CONTRACT_PAYMENT", new DetailRoute("contract/contractPaymentPlan", "id"));
        DETAIL_ROUTES.put("CONTRACT_RECORD", new DetailRoute("contract/contractPaymentRecord", "recordId"));

        DETAIL_ROUTES.put("FOLLOW_UP_RECORD", new DetailRoute("follow/record", "id"));
        DETAIL_ROUTES.put("FOLLOW_UP_PLAN", new DetailRoute("follow/plan", "id"));
    }
}
