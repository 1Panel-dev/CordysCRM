package cn.cordys.common.mapper;

import cn.cordys.common.mapper.WriteReceiptMapper.Module;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 只在带有助手授权的业务事务中使用，参数均由已认证身份和受控路由提供。 */
public interface ExtAgentWriteReceiptMapper {

    record Authorization(String tool, String moduleKey, String proofHash, String targetVersions, long expiresAt) {
        @Override
        public String toString() {
            return tool;
        }
    }

    record Version(String id, Long updateTime) {
    }

    Authorization lockItem(@Param("org") String org, @Param("user") String user,
                           @Param("id") String id, @Param("item") int item);

    List<Version> lockTargets(@Param("module") Module module, @Param("org") String org,
                              @Param("targets") List<String> targets);

    int consumed(@Param("id") String id, @Param("item") int item, @Param("targets") List<String> targets);

    void record(@Param("id") String id, @Param("item") int item, @Param("targets") List<String> targets,
                @Param("createdId") String createdId, @Param("now") long now);
}
