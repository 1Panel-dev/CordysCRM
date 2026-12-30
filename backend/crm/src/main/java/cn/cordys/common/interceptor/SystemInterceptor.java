package cn.cordys.common.interceptor;

import cn.cordys.common.handler.CompressedTextHandler;
import cn.cordys.common.util.CompressUtils;
import cn.cordys.config.MybatisInterceptorConfig;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.contract.domain.ContractInvoiceSnapshot;
import cn.cordys.crm.contract.domain.ContractSnapshot;
import cn.cordys.crm.opportunity.domain.OpportunityQuotationSnapshot;
import cn.cordys.crm.system.domain.Announcement;
import cn.cordys.crm.system.domain.MessageTask;
import cn.cordys.crm.system.domain.Notification;
import cn.cordys.crm.system.domain.OperationLogBlob;
import cn.cordys.crm.system.domain.OrganizationConfigDetail;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统拦截器配置类
 * <p>
 * 该类用于配置 MyBatis 的拦截器，特别是字段压缩等功能的配置。
 * </p>
 */
@Configuration
public class SystemInterceptor {

    /**
     * 配置系统拦截器列表
     *
     * @return 返回 MyBatis 拦截器配置列表，目前支持字段压缩等功能。
     */
    @Bean
    public List<MybatisInterceptorConfig> systemCompressConfigs() {
        List<MybatisInterceptorConfig> configList = new ArrayList<>();

        configList
                .add(new MybatisInterceptorConfig(MessageTask.class, "template", CompressUtils.class, "zip", "unzip"));
        configList
                .add(new MybatisInterceptorConfig(Announcement.class, "content", CompressUtils.class, "zip", "unzip"));
        configList
                .add(new MybatisInterceptorConfig(Announcement.class, "receiver", CompressUtils.class, "zip", "unzip"));
        configList.add(
                new MybatisInterceptorConfig(Announcement.class, "receiveType", CompressUtils.class, "zip", "unzip"));
        configList.add(new MybatisInterceptorConfig(OrganizationConfigDetail.class, "content", CompressUtils.class,
                "zip", "unzip"));
        configList
                .add(new MybatisInterceptorConfig(Notification.class, "content", CompressUtils.class, "zip", "unzip"));

        configList.add(new MybatisInterceptorConfig(OperationLogBlob.class, "originalValue", CompressUtils.class, "zip",
                "unzip"));

        configList.add(new MybatisInterceptorConfig(OpportunityQuotationSnapshot.class, "quotationProp",
                CompressUtils.class, "zipString", "unzipString"));
        configList.add(new MybatisInterceptorConfig(ContractSnapshot.class, "contractProp", CompressUtils.class,
                "zipString", "unzipString"));
        configList.add(new MybatisInterceptorConfig(ContractInvoiceSnapshot.class, "invoiceProp", CompressUtils.class,
                "zipString", "unzipString"));

        // 会话历史按实体读写。反馈详情等非实体投影在对应 XML 显式解压。
        configList.add(new MybatisInterceptorConfig(AgentMessage.class, "content", CompressedTextHandler.class,
                "encode", "decode"));
        // AI 执行日志由 AgentTraceTextHandler 按内容选择压缩，不能在通用拦截器重复处理。
        return configList;
    }
}
