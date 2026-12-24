package cn.cordys.crm.follow.constants;

import cn.cordys.crm.system.constants.NotificationConstants;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 跟进评论对象及其通知事件。回复沿用消息任务中已保存的 REPALY 事件键。
 */
@Getter
@RequiredArgsConstructor
public enum FollowUpCommentTargetType {
    PLAN(NotificationConstants.Event.FOLLOW_UP_PLAN_COMMENT,
            NotificationConstants.Event.FOLLOW_UP_PLAN_COMMENT_REPALY,
            NotificationConstants.Event.FOLLOW_UP_PLAN_COMMENT_MENTIONED),
    RECORD(NotificationConstants.Event.FOLLOW_UP_RECORD_COMMENT,
            NotificationConstants.Event.FOLLOW_UP_RECORD_COMMENT_REPALY,
            NotificationConstants.Event.FOLLOW_UP_RECORD_COMMENT_MENTIONED);

    private final String commentEvent;
    private final String replyEvent;
    private final String mentionEvent;
}
