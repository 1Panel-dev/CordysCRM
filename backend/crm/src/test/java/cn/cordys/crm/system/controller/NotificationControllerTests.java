package cn.cordys.crm.system.controller;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.dto.OptionCountDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.Notification;
import cn.cordys.crm.system.dto.request.NotificationRequest;
import cn.cordys.crm.system.dto.response.NotificationCategoryDTO;
import cn.cordys.crm.system.dto.response.NotificationDTO;
import cn.cordys.crm.system.mapper.ExtNotificationMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class NotificationControllerTests extends BaseTest {

    public static final String NOTIFICATION_LIST_PAGE = "/notification/list/all/page";
    public static final String NOTIFICATION_READ = "/notification/read/";
    public static final String NOTIFICATION_READ_ALL = "/notification/read/all";
    public static final String NOTIFICATION_COUNT = "/notification/count";
    public static final String NOTIFICATION_LAST_LIST = "/notification/last/list";
    public static final String ANNOUNCEMENT_LAST_LIST = "/notification/last/announcement/list";

    @Resource
    private ExtNotificationMapper extNotificationMapper;
    @Resource
    private BaseMapper<Notification> notificationMapper;

    void saveNotice(String type) {
        notificationMapper.insert(newNotice(type));
    }

    private Notification newNotice(String type) {
        Notification notification = new Notification();
        notification.setId(IDGenerator.nextStr());
        notification.setSubject("功能用例更新通知");
        notification.setOperator("admin");
        notification.setOperation("UPDATE");
        notification.setResourceType(type);
        notification.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        notification.setResourceName("功能用例导入测4");
        notification.setType("SYSTEM_NOTICE");
        notification.setStatus(NotificationConstants.Status.UNREAD.name());
        notification.setCreateTime(System.currentTimeMillis());
        notification.setReceiver("admin");
        notification.setContent("nihao".getBytes());
        notification.setCreateUser("admin");
        notification.setUpdateUser("admin");
        notification.setUpdateTime(System.currentTimeMillis());
        notification.setResourceId("dd");
        return notification;
    }

    @Test
    @Order(1)
    void getNotificationSuccess() throws Exception {
        saveNotice("CUSTOMER");
        NotificationRequest notificationRequest = new NotificationRequest();
        notificationRequest.setPageSize(10);
        notificationRequest.setCurrent(1);
        notificationRequest.setReceiver("admin");
        notificationRequest.setType("SYSTEM_NOTICE");
        notificationRequest.setResourceType("CASE");
        MvcResult mvcResult = this.requestPostWithOkAndReturn(NOTIFICATION_LIST_PAGE, notificationRequest);
        Pager<List<Notification>> tableData = JSON.parseObject(JSON.toJSONString(
                JSON.parseObject(mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8), ResultHolder.class)
                        .getData()),
                Pager.class);
        //返回值的页码和当前页码相同
        Assertions.assertEquals(tableData.getCurrent(), notificationRequest.getCurrent());
        Assertions.assertTrue(tableData.getList().isEmpty());
    }

    @Test
    @Order(2)
    void setNotificationReadSuccess() throws Exception {
        Notification notification = new Notification();
        notification.setStatus(NotificationConstants.Status.UNREAD.name());
        notification.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        List<NotificationDTO> notifications = extNotificationMapper.selectByAnyOne(notification);
        NotificationDTO notificationDTO = notifications.stream()
                .filter(item -> Strings.CS.equals(item.getReceiver(), InternalUser.ADMIN.getValue()))
                .findFirst()
                .get();
        this.requestGetWithOkAndReturn(NOTIFICATION_READ + notificationDTO.getId());
        notification.setStatus(NotificationConstants.Status.READ.name());
        List<NotificationDTO> readNotifications = extNotificationMapper.selectByAnyOne(notification);
        Assertions.assertFalse(readNotifications.isEmpty());
    }

    @Test
    @Order(3)
    void setNotificationReadAll() throws Exception {
        saveNotice("CUSTOMER");
        this.requestGetWithOk(NOTIFICATION_READ_ALL);
        Notification notification = new Notification();
        notification.setStatus(NotificationConstants.Status.READ.name());
        notification.setOrganizationId(DEFAULT_ORGANIZATION_ID);
        List<NotificationDTO> notifications = extNotificationMapper.selectByAnyOne(notification);
        Assertions.assertFalse(notifications.isEmpty());
    }

    @Test
    @Order(4)
    void getNotificationCount() throws Exception {
        saveNotice("CUSTOMER");
        saveNotice("CLUE");
        saveNotice("BUSINESS");
        saveNotice("ANNOUNCEMENT");
        NotificationRequest notificationRequest = new NotificationRequest();
        notificationRequest.setPageSize(10);
        notificationRequest.setCurrent(1);
        notificationRequest.setReceiver("admin");
        notificationRequest.setType("SYSTEM_NOTICE");
        MvcResult mvcResult = this.requestPostWithOkAndReturn(NOTIFICATION_COUNT, notificationRequest);
        String updateReturnData = mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ResultHolder resultHolder = JSON.parseObject(updateReturnData, ResultHolder.class);
        List<OptionDTO> options = JSON.parseArray(JSON.toJSONString(resultHolder.getData()), OptionDTO.class);
        Assertions.assertFalse(options.isEmpty());
    }

    @Test
    void listCategoriesSeparatesCustomFormsAndCountsReadMessages() throws Exception {
        String resourceId = IDGenerator.nextStr();
        String firstFormId = IDGenerator.nextStr();
        String secondFormId = IDGenerator.nextStr();
        Notification firstUnread = newNotice("CUSTOM_FORM");
        firstUnread.setFormType(firstFormId);
        Notification firstRead = newNotice(firstFormId);
        firstRead.setStatus(NotificationConstants.Status.READ.name());
        Notification secondRead = newNotice("CUSTOM_FORM");
        secondRead.setFormType(secondFormId);
        secondRead.setStatus(NotificationConstants.Status.READ.name());
        Notification otherReceiver = newNotice(firstFormId);
        otherReceiver.setReceiver(IDGenerator.nextStr());

        Notification mention = newNotice(firstFormId);
        mention.setOperation(NotificationConstants.Event.APPROVAL_COMMENT_MENTIONED);
        Notification announcement = newNotice(firstFormId);
        announcement.setType(NotificationConstants.Type.ANNOUNCEMENT_NOTICE.name());
        Notification legacyAnnouncement = newNotice("ANNOUNCEMENT_NOTICE");

        try {
            List<Notification> notices = List.of(firstUnread, firstRead, secondRead, otherReceiver, mention,
                    announcement, legacyAnnouncement);
            for (Notification notice : notices) {
                notice.setSubject(resourceId);
                notice.setResourceId(resourceId);
                notificationMapper.insert(notice);
            }
            NotificationRequest request = new NotificationRequest();
            request.setSubject(resourceId);
            request.setReceiver(otherReceiver.getReceiver());
            request.setExcludeMentionsAndAnnouncements(true);
            MvcResult result = requestPostWithOkAndReturn("/notification/categories", request);
            ResultHolder response = JSON.parseObject(
                    result.getResponse().getContentAsString(StandardCharsets.UTF_8), ResultHolder.class);
            List<NotificationCategoryDTO> categories =
                    JSON.parseArray(JSON.toJSONString(response.getData()), NotificationCategoryDTO.class);

            Assertions.assertEquals(2, categories.size());
            NotificationCategoryDTO first = categories.stream()
                    .filter(category -> firstFormId.equals(category.getKey()))
                    .findFirst().orElseThrow();
            Assertions.assertEquals(0, first.getUnreadCount());
            Assertions.assertEquals(1, first.getTotalCount());

            // 保留请求中的其他接收人，列表和未读统计都应只返回当前用户的数据。
            request.setResourceType(firstFormId);
            request.setCurrent(1);
            request.setPageSize(10);
            result = requestPostWithOkAndReturn(NOTIFICATION_LIST_PAGE, request);
            List<NotificationDTO> noticesOnPage = getPageResult(result, NotificationDTO.class).getList();
            Assertions.assertEquals(1, noticesOnPage.size());
            Assertions.assertEquals(firstRead.getId(), noticesOnPage.getFirst().getId());

            result = requestPostWithOkAndReturn(NOTIFICATION_COUNT, request);
            List<OptionCountDTO> counts = getResultDataArray(result, OptionCountDTO.class);
            Assertions.assertEquals(List.of(new OptionCountDTO("total", 1),
                    new OptionCountDTO(firstUnread.getResourceType(), 1)), counts);
        } finally {
            extNotificationMapper.deleteByResourceId(resourceId);
        }
    }

    @Test
    @Order(5)
    void getNotificationLast() throws Exception {
        saveNotice("CUSTOMER");
        saveNotice("CLUE");
        saveNotice("BUSINESS");
        saveNotice("ANNOUNCEMENT");
        MvcResult mvcResult = this.requestGetWithOkAndReturn(NOTIFICATION_LAST_LIST);
        String updateReturnData = mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ResultHolder resultHolder = JSON.parseObject(updateReturnData, ResultHolder.class);
        List<NotificationDTO> options = JSON.parseArray(JSON.toJSONString(resultHolder.getData()),
                NotificationDTO.class);
        Assertions.assertFalse(options.isEmpty());
    }

    @Test
    @Order(6)
    void getNotificationAnnLast() throws Exception {
        saveNotice("ANNOUNCEMENT_NOTICE");
        saveNotice("ANNOUNCEMENT_NOTICE");
        MvcResult mvcResult = this.requestGetWithOkAndReturn(ANNOUNCEMENT_LAST_LIST);
        String updateReturnData = mvcResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ResultHolder resultHolder = JSON.parseObject(updateReturnData, ResultHolder.class);
        List<NotificationDTO> options = JSON.parseArray(JSON.toJSONString(resultHolder.getData()),
                NotificationDTO.class);
        Assertions.assertFalse(options.isEmpty());
    }

}
