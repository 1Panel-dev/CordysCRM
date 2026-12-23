package cn.cordys.crm.system.job.listener;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadOwnerHistoryService;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 线索池回收监听器
 * 负责监听执行事件并将符合条件的线索回收到线索池
 */
@Component
@Slf4j
public class LeadPoolRecycleListener implements ApplicationListener<ExecuteEvent> {

    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<LeadPool> leadPoolMapper;
    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> leadPoolRecycleRuleMapper;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private LeadOwnerHistoryService leadOwnerHistoryService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;

    @Override
    public void onApplicationEvent(ExecuteEvent event) {
        try {
            recycle();
        } catch (Exception e) {
            log.error("定时回收线索池异常：", e.getMessage());
        }
    }

    /**
     * 回收线索到线索池
     */
    public void recycle() {
        log.info("开始回收线索资源");

        // 获取启用的自动回收线索池
        List<LeadPool> enabledPools = getEnabledPools();
        if (CollectionUtils.isEmpty(enabledPools)) {
            log.info("没有启用的自动回收线索池，回收任务结束");
            return;
        }

        // 获取所有者到线索池的最佳匹配映射
        Map<List<String>, LeadPool> ownersPoolMap = leadPoolService.getOwnersBestMatchPoolMap(enabledPools);
        List<String> recycleOwnersIds = ownersPoolMap.keySet().stream()
                .flatMap(List::stream)
                .toList();

        // 获取需要检查的线索列表
        List<Lead> leads = getLeadsForRecycle(recycleOwnersIds);
        if (CollectionUtils.isEmpty(leads)) {
            log.info("没有需要回收的线索，回收任务结束");
            return;
        }

        // 获取线索池回收规则
        Map<String, LeadPoolRecycleRule> recycleRuleMap = getRecycleRules(enabledPools);

        // 处理每个线索的回收
        processLeadsRecycle(leads, ownersPoolMap, recycleRuleMap);

        log.info("线索资源回收完成");
    }

    /**
     * 获取启用的自动回收线索池
     */
    private List<LeadPool> getEnabledPools() {
        LambdaQueryWrapper<LeadPool> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(LeadPool::getEnable, true)
                .eq(LeadPool::getAuto, true);
        return leadPoolMapper.selectListByLambda(queryWrapper);
    }

    /**
     * 获取需要检查回收的线索
     */
    private List<Lead> getLeadsForRecycle(List<String> ownerIds) {
        LambdaQueryWrapper<Lead> leadQueryWrapper = new LambdaQueryWrapper<>();
        leadQueryWrapper.in(Lead::getOwner, ownerIds)
                .eq(Lead::getInSharedPool, false);
        return leadMapper.selectListByLambda(leadQueryWrapper);
    }

    /**
     * 获取线索池回收规则
     */
    private Map<String, LeadPoolRecycleRule> getRecycleRules(List<LeadPool> pools) {
        List<String> poolIds = pools.stream()
                .map(LeadPool::getId)
                .toList();
        LambdaQueryWrapper<LeadPoolRecycleRule> ruleQueryWrapper = new LambdaQueryWrapper<>();
        ruleQueryWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);
        List<LeadPoolRecycleRule> recycleRules = leadPoolRecycleRuleMapper.selectListByLambda(ruleQueryWrapper);
        return recycleRules.stream()
                .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, rule -> rule));
    }

    /**
     * 处理线索回收
     */
    private void processLeadsRecycle(List<Lead> leads, Map<List<String>, LeadPool> ownersPoolMap,
            Map<String, LeadPoolRecycleRule> recycleRuleMap) {
        leads.forEach(lead -> ownersPoolMap.forEach((ownerIds, pool) -> {
            if (ownerIds.contains(lead.getOwner()) && StringUtils.isBlank(lead.getTransitionId())) {
                // 满足负责人配置自动回收&&未转客户的线索
                LeadPoolRecycleRule rule = recycleRuleMap.get(pool.getId());
                if (rule != null && leadPoolService.checkRecycled(lead, rule)) {
                    recycleLeadToPool(lead, pool);
                }
            }
        }));
    }

    /**
     * 将线索回收到线索池
     */
    private void recycleLeadToPool(Lead lead, LeadPool pool) {
        // 发送消息通知(按消息任务配置读取接收人/模板/接收方式), 接收人默认取原负责人
        commonNoticeSendService.sendNoticeByConfig(
                NotificationConstants.Module.CLUE,
                NotificationConstants.Event.CLUE_AUTOMATIC_MOVE_POOL,
                InternalUser.ADMIN.getValue(),
                lead.getOrganizationId(),
                true, true,
                lead, null, lead, null);

        // 记录责任人历史
        leadOwnerHistoryService.add(lead, InternalUser.ADMIN.getValue(), false);

        // 更新线索数据
        lead.setPoolId(pool.getId());
        lead.setInSharedPool(true);
        lead.setOwner(null);
        lead.setCollectionTime(null);
        lead.setReasonId("system");
        lead.setUpdateUser(InternalUser.ADMIN.getValue());
        lead.setUpdateTime(System.currentTimeMillis());

        // 回收线索至线索池
        extLeadMapper.moveToPool(lead);
    }
}
