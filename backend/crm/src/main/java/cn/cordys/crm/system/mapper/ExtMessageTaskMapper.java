package cn.cordys.crm.system.mapper;

import cn.cordys.crm.system.domain.MessageTask;
import cn.cordys.crm.system.dto.message.MessageRequest;
import cn.cordys.crm.system.dto.message.MessageTaskCountDTO;
import cn.cordys.crm.system.dto.message.MessageTaskResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtMessageTaskMapper {

    List<MessageTask> getEnableMessageTaskByReceiveTypeAndTaskType(@Param("module") String taskType,
            @Param("organizationId") String organizationId);

    List<MessageTaskCountDTO> getTaskTypeCount(@Param("organizationId") String organizationId,
            @Param("type") String type);

    List<MessageTaskResponse> getMessageList(@Param("request") MessageRequest request);

    void moveUpTask(@Param("end") Long end, @Param("taskType") String taskType, @Param("pos") Long pos);

    void moveDownTask(@Param("end") Long end, @Param("taskType") String taskType, @Param("pos") Long pos);

    Long selectNextPos(@Param("orgId") String orgId, @Param("taskType") String taskType);
}
