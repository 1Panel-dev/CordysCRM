package cn.cordys.crm.home.dto.request;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.crm.home.constants.HomeStatisticPeriod;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 线索与商机首页统计共用的查询范围，显式起止时间优先于本期默认值。
 *
 * @author jianxing
 */
@Data
@NoArgsConstructor
public class HomeStatisticSearchWrapperRequest {

    private HomeStatisticSearchRequest staticRequest;
    private DeptDataPermissionDTO dataPermission;
    private String orgId;
    private String userId;

    public HomeStatisticSearchWrapperRequest(HomeStatisticSearchRequest staticRequest,
            DeptDataPermissionDTO dataPermission,
            String orgId, String userId) {
        this.staticRequest = staticRequest;
        this.dataPermission = dataPermission;
        this.orgId = orgId;
        this.userId = userId;
    }

    public boolean comparePeriod() {
        return StringUtils.isNotBlank(staticRequest.getPeriod())
                && BooleanUtils.isTrue(staticRequest.getPriorPeriodEnable());
    }

    public Long getStartTime() {
        Long startTime = staticRequest.getStartTime();
        if (startTime != null || StringUtils.isBlank(staticRequest.getPeriod())) {
            return startTime;
        }
        return periodStart(0);
    }

    @JsonIgnore
    public void setStartTime(Long startTime) {
        staticRequest.setStartTime(startTime);
    }

    public Long getPeriodStartTime() {
        if (StringUtils.isBlank(staticRequest.getPeriod())) {
            return staticRequest.getStartTime();
        }
        return periodStart(-1);
    }

    public Long getPeriodEndTime() {
        if (StringUtils.isBlank(staticRequest.getPeriod())) {
            return staticRequest.getEndTime();
        }
        return periodStart(0) - 1;
    }

    public Long getEndTime() {
        Long endTime = staticRequest.getEndTime();
        if (endTime != null || StringUtils.isBlank(staticRequest.getPeriod())) {
            return endTime;
        }
        return periodStart(1) - 1;
    }

    /**
     * 仅用于已指定周期的查询。线索和商机 SQL 用毫秒闭区间，结束值取下一周期开始前一毫秒。
     *
     * @param offset 相对本期的周期数，上一期为 -1，下一期为 1
     */
    private long periodStart(int offset) {
        LocalDate now = LocalDate.now();
        HomeStatisticPeriod period = EnumUtils.valueOf(HomeStatisticPeriod.class, staticRequest.getPeriod());
        LocalDate start = switch (period) {
        case TODAY -> now.plusDays(offset);
        case THIS_WEEK -> now.with(DayOfWeek.MONDAY).plusWeeks(offset);
        case THIS_MONTH -> now.withDayOfMonth(1).plusMonths(offset);
        case THIS_YEAR -> now.withDayOfYear(1).plusYears(offset);
        };
        return start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    @JsonIgnore
    public void setEndTime(Long endTime) {
        staticRequest.setEndTime(endTime);
    }
}
