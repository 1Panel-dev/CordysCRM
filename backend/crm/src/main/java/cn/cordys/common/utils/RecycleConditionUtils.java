package cn.cordys.common.utils;

import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.constants.RecycleConditionColumnKey;
import cn.cordys.crm.system.constants.RecycleConditionOperator;
import cn.cordys.crm.system.constants.RecycleConditionScopeKey;
import cn.cordys.crm.system.dto.RuleConditionDTO;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Predicate;

/**
 * 回收规则工具类
 */
public class RecycleConditionUtils {

    private static final int FIX_TIME_LEN = 2;
    private static final int DYNAMIC_TIME_LEN = 1;
    private static final int CUSTOM_TIME_LEN = 3;

    /**
     * 将旧版动态时间原地转换为自定义时间。调用方按业务筛选适用列，未知单位保留原值。
     */
    public static void normalizeLegacyDynamicTime(RuleConditionDTO condition) {
        if (!Strings.CS.equals(condition.getOperator(), RecycleConditionOperator.DYNAMICS.name())) {
            return;
        }
        String[] parts = condition.getValue().split(",");
        if (parts.length != 2) {
            return;
        }
        String unit = switch (parts[1]) {
        case "day" -> "BEFORE_DAY";
        case "month" -> "BEFORE_MONTH";
        case "week" -> "BEFORE_WEEK";
        default -> parts[1];
        };
        condition.setValue("CUSTOM," + parts[0] + "," + unit);
    }

    /**
     * 按保存顺序短路匹配回收条件，只有 AND 要求全部满足。各模块负责单个条件的判断。
     */
    public static boolean matchesRule(String operator, String conditionJson, Predicate<RuleConditionDTO> matches) {
        boolean allMatch = Strings.CS.equals(CombineSearch.SearchMode.AND.name(), operator);
        List<RuleConditionDTO> conditions = JSON.parseArray(conditionJson, RuleConditionDTO.class);
        return allMatch ? conditions.stream().allMatch(matches) : conditions.stream().anyMatch(matches);
    }

    /**
     * 匹配公海和线索池的回收时间。入库范围同时包含创建和领取时优先创建，均未指定时任一时间匹配即可。
     */
    public static boolean matchPoolTime(RuleConditionDTO condition, Long createTime, Long collectionTime,
            Long followTime) {
        if (!Strings.CS.equals(condition.getColumn(), RecycleConditionColumnKey.STORAGE_TIME)) {
            return matchTime(condition, followTime);
        }
        if (condition.getScope().contains(RecycleConditionScopeKey.CREATED)) {
            return matchTime(condition, createTime);
        }
        if (condition.getScope().contains(RecycleConditionScopeKey.PICKED)) {
            return matchTime(condition, collectionTime);
        }
        return matchTime(condition, createTime) || matchTime(condition, collectionTime);
    }

    /**
     * 计算回收天数
     *
     * @param conditions  回收条件
     * @param reserveTime 回收时间
     * @return 回收天数
     */
    public static Integer calcRecycleDays(List<RuleConditionDTO> conditions, Long reserveTime) {
        List<RuleConditionDTO> reservedConditions = conditions.stream()
                .filter(condition -> RecycleConditionColumnKey.matchReserved(condition.getColumn())).toList();
        if (CollectionUtils.isEmpty(reservedConditions)) {
            return null;
        }
        RuleConditionDTO condition = reservedConditions.getFirst();
        if (Strings.CS.equals(condition.getOperator(), RecycleConditionOperator.FIXED.name())) {
            return null;
        }

        //动态非自定义时间也按照区间处理
        if (StringUtils.isNotBlank(condition.getValue())
                && StringUtils.split(condition.getValue(), ",").length == DYNAMIC_TIME_LEN) {
            return null;
        }
        LocalDateTime dynamicTime = condition.getDynamicTime();
        if (dynamicTime == null) {
            return null;
        }
        LocalDateTime pickedTime = Instant.ofEpochMilli(reserveTime).atZone(ZoneId.systemDefault()).toLocalDateTime();
        long betweenDays = ChronoUnit.DAYS.between(dynamicTime, pickedTime);
        if (!pickedTime.toLocalTime().equals(LocalDateTime.MIN.toLocalTime())) {
            betweenDays++;
        }
        return betweenDays < 0 ? 0 : (int) betweenDays;
    }

    /**
     * 匹配回收时间
     *
     * @param condition 回收条件
     * @param matchTime 匹配时间
     * @return 是否匹配
     */
    public static boolean matchTime(RuleConditionDTO condition, Long matchTime) {
        if (matchTime == null) {
            // 无时间匹配, 也满足回收条件
            return true;
        }
        boolean match = false;
        if (Strings.CS.equals(condition.getOperator(), RecycleConditionOperator.FIXED.name())
                && StringUtils.isNotBlank(condition.getValue())) {
            // 固定时间
            String[] split = StringUtils.split(condition.getValue(), ",");
            if (split.length == FIX_TIME_LEN) {
                match = matchTime >= Long.parseLong(split[0]) && matchTime <= Long.parseLong(split[1]);
            }
        } else {
            //动态非自定义时间也按照区间处理
            String[] split = StringUtils.split(condition.getValue(), ",");
            // 动态自定义时间
            if (split.length == DYNAMIC_TIME_LEN) {
                List<Long> dynamicTimeList = condition.getDynamicTimeList();
                match = matchTime >= dynamicTimeList.get(0) && matchTime <= dynamicTimeList.get(1);
            } else {
                LocalDateTime dynamicTime = condition.getDynamicTime();
                if (dynamicTime != null) {
                    //这里区分日期前，日期后
                    LocalDateTime pickedTime = Instant.ofEpochMilli(matchTime).atZone(ZoneId.systemDefault())
                            .toLocalDateTime();
                    if (split.length == FIX_TIME_LEN) {
                        match = pickedTime.isBefore(dynamicTime);
                    }
                    if (split.length == CUSTOM_TIME_LEN) {
                        String dateUnit = split[2];
                        if (dateUnit.contains("BEFORE")) {
                            match = pickedTime.isBefore(dynamicTime);
                        } else {
                            match = pickedTime.isAfter(dynamicTime);
                        }
                    }
                }
            }
        }
        return match;
    }
}
