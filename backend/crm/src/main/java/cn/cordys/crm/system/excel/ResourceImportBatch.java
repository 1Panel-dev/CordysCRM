package cn.cordys.crm.system.excel;

import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.domain.BaseResourceField;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.EntityTableMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections.CollectionUtils;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 资源导入的批量写入逻辑。主表由业务模块处理，普通字段和大字段分别使用各自的实体和 Mapper。
 */
@RequiredArgsConstructor
public final class ResourceImportBatch<F extends BaseResourceField, B extends BaseResourceField> {
    private final SqlSessionFactory sqlSessionFactory;
    private final BaseMapper<F> fieldMapper;
    private final Supplier<F> newField;
    private final BaseMapper<B> blobMapper;
    private final Supplier<B> newBlob;

    /**
     * 新增主表记录后，按原顺序写入两类字段。
     */
    public void insertFields(List<BaseResourceSubField> fields, List<BaseResourceSubField> blobs) {
        fieldMapper.batchInsert(fields.stream().map(value -> BeanUtils.copyBean(newField.get(), value)).toList());
        blobMapper.batchInsert(blobs.stream().map(value -> BeanUtils.copyBean(newBlob.get(), value)).toList());
    }

    /**
     * 调用方须先完成权限过滤并保存旧值。主表与已有字段在同一个批处理会话中更新，
     * 刷新后再插入缺失字段，最后清除查询缓存，供调用方回读并记录差异。
     */
    public <M> void update(Class<M> mapperType, Consumer<M> updateResources, List<BaseResourceSubField> fields,
            List<BaseResourceSubField> blobs) {
        List<F> inserts;
        List<B> blobInserts;
        // 独立打开的批处理会话由本方法关闭。关闭也失败时，保留原始写入异常。
        try (SqlSession session = sqlSessionFactory.openSession(ExecutorType.BATCH)) {
            M mapper = session.getMapper(mapperType);
            CommonMapper commonMapper = session.getMapper(CommonMapper.class);
            updateResources.accept(mapper);
            inserts = updateExisting(commonMapper, fields, fieldMapper, newField);
            blobInserts = updateExisting(commonMapper, blobs, blobMapper, newBlob);
            session.flushStatements();
        }
        if (!inserts.isEmpty()) {
            fieldMapper.batchInsert(inserts);
        }
        if (!blobInserts.isEmpty()) {
            blobMapper.batchInsert(blobInserts);
        }
        // 通过 Spring 获取的查询会话可能绑定当前事务，须交还给 Spring。
        SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
        try {
            currentSession.clearCache();
        } finally {
            SqlSessionUtils.closeSqlSession(currentSession, sqlSessionFactory);
        }
    }

    private <T extends BaseResourceField> List<T> updateExisting(CommonMapper commonMapper,
            List<BaseResourceSubField> values, BaseMapper<T> mapper, Supplier<T> factory) {
        if (CollectionUtils.isEmpty(values)) {
            return List.of();
        }
        List<String> ids = values.stream().map(BaseResourceSubField::getId).toList();
        Map<String, T> existing = mapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(BaseResourceField::getId, Function.identity()));
        // 表名只取自业务实体的映射，不接受导入文件中的值。
        String table = EntityTableMapper.generateTableName(factory.get().getClass());
        List<T> inserts = new ArrayList<>();
        for (BaseResourceSubField value : values) {
            if (existing.containsKey(value.getId())) {
                commonMapper.updateCustomerField(table, value);
            } else {
                inserts.add(BeanUtils.copyBean(factory.get(), value));
            }
        }
        return inserts;
    }

    /**
     * 在业务模块计算差异后消费当前记录的日志上下文，防止其被下一条记录复用。
     */
    public static void appendUpdateLog(List<LogDTO> logs, String orgId, String id, String userId, String module,
            String name) {
        LogContextInfo context = OperationLogContext.getContext();
        if (context != null) {
            LogDTO log = new LogDTO(orgId, id, userId, LogType.UPDATE, module, name);
            log.setOriginalValue(context.getOriginalValue());
            log.setModifiedValue(context.getModifiedValue());
            logs.add(log);
            OperationLogContext.clear();
        }
    }
}
