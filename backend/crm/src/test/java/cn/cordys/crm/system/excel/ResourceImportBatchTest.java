package cn.cordys.crm.system.excel;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.domain.ContractField;
import cn.cordys.crm.contract.domain.ContractFieldBlob;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.mybatis.BaseMapper;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mybatis.spring.SqlSessionHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResourceImportBatchTest {
    @Mock
    private SqlSessionFactory sessions;
    @Mock
    private SqlSession batch;
    @Mock
    private SqlSession current;
    @Mock
    private ExtContractMapper resources;
    @Mock
    private CommonMapper updates;
    @Mock
    private BaseMapper<ContractField> fields;
    @Mock
    private BaseMapper<ContractFieldBlob> blobs;
    private ResourceImportBatch<ContractField, ContractFieldBlob> importer;

    @BeforeEach
    void setUp() {
        importer = new ResourceImportBatch<>(sessions, fields, ContractField::new, blobs, ContractFieldBlob::new);
    }

    @Test
    void insertsKeepSubtableKeysAndUseSeparateMappers() {
        importer.insertFields(List.of(value("first"), value("second")), List.of(value("blob")));

        verify(fields).batchInsert(argThat(rows -> rows.size() == 2
                && matches(rows.getFirst(), "first") && matches(rows.getLast(), "second")));
        verify(blobs).batchInsert(argThat(rows -> rows.size() == 1 && matches(rows.getFirst(), "blob")));
        verifyNoInteractions(sessions);
    }

    @Test
    void updatesExistingFieldsBeforeInsertingMissingValuesAndClearingCache() {
        openBatch();
        when(sessions.getConfiguration()).thenReturn(new Configuration());
        when(sessions.openSession(ExecutorType.SIMPLE)).thenReturn(current);
        Contract contract = new Contract();
        ContractField existing = new ContractField();
        existing.setId("old");
        ContractFieldBlob existingBlob = new ContractFieldBlob();
        existingBlob.setId("old-blob");
        when(fields.selectByIds(List.of("old", "new"))).thenReturn(List.of(existing));
        when(blobs.selectByIds(List.of("new-blob", "old-blob"))).thenReturn(List.of(existingBlob));
        var old = value("old");
        var oldBlob = value("old-blob");

        importer.update(ExtContractMapper.class, mapper -> mapper.updateContract(contract),
                List.of(old, value("new")), List.of(value("new-blob"), oldBlob));

        var order = inOrder(resources, updates, batch, fields, blobs, current);
        order.verify(resources).updateContract(contract);
        order.verify(updates).updateCustomerField("contract_field", old);
        order.verify(updates).updateCustomerField("contract_field_blob", oldBlob);
        order.verify(batch).flushStatements();
        order.verify(batch).close();
        order.verify(fields).batchInsert(argThat(rows -> rows.size() == 1 && matches(rows.getFirst(), "new")));
        order.verify(blobs).batchInsert(argThat(rows -> rows.size() == 1 && matches(rows.getFirst(), "new-blob")));
        order.verify(current).clearCache();
        order.verify(current).close();
    }

    @Test
    void returnsTheQuerySessionToSpringWithoutClosingTheOuterTransaction() {
        openBatch();
        when(sessions.getConfiguration()).thenReturn(new Configuration());
        var holder = new SqlSessionHolder(current, ExecutorType.SIMPLE, null);
        holder.setSynchronizedWithTransaction(true);
        TransactionSynchronizationManager.bindResource(sessions, holder);
        try {
            importer.update(ExtContractMapper.class, mapper -> mapper.updateContract(new Contract()),
                    List.of(), List.of());

            verify(batch).close();
            verify(current).clearCache();
            verify(current, never()).close();
            assertSame(holder, TransactionSynchronizationManager.getResource(sessions));
            assertFalse(holder.isOpen(), "本次导入应归还对事务会话的引用");
        } finally {
            TransactionSynchronizationManager.unbindResource(sessions);
        }
    }

    @Test
    void failedFlushClosesSessionWithoutInsertingOrReadingBack() {
        openBatch();
        var failure = new IllegalStateException("flush failed");
        when(batch.flushStatements()).thenThrow(failure);

        var thrown = assertThrows(IllegalStateException.class, () -> importer.update(ExtContractMapper.class,
                mapper -> mapper.updateContract(new Contract()), List.of(value("new")), List.of()));

        assertSame(failure, thrown);
        verify(batch).close();
        verify(fields).selectByIds(List.of("new"));
        verifyNoMoreInteractions(fields);
        verifyNoInteractions(blobs, updates, current);
    }

    @Test
    void keepsTheWriteFailureWhenClosingTheBatchAlsoFails() {
        openBatch();
        var writeFailure = new IllegalStateException("write failed");
        var closeFailure = new IllegalStateException("close failed");
        doThrow(closeFailure).when(batch).close();

        var error = assertThrows(IllegalStateException.class, () -> importer.update(ExtContractMapper.class,
                mapper -> {
                    throw writeFailure;
                }, List.of(), List.of()));

        assertSame(writeFailure, error);
        assertEquals(List.of(closeFailure), List.of(error.getSuppressed()));
        verifyNoInteractions(fields, blobs, updates, current);
    }

    @Test
    void consumesOnlyTheCurrentRowsLog() {
        var logs = new ArrayList<LogDTO>();
        // 外层对应导入入口，内层对应单条记录，由 appendUpdateLog 消费。
        OperationLogContext.putEmptySpan();
        try {
            OperationLogContext.putEmptySpan();
            OperationLogContext.setContext(LogContextInfo.builder().originalValue("old").modifiedValue("new").build());
            ResourceImportBatch.appendUpdateLog(logs, "org", "first", "user", LogModule.CONTRACT_INDEX, "合同");
            assertNull(OperationLogContext.getContext());
            ResourceImportBatch.appendUpdateLog(logs, "org", "second", "user", LogModule.CONTRACT_INDEX, "合同");

            assertEquals(1, logs.size());
            LogDTO log = logs.getFirst();
            assertEquals("first", log.getResourceId());
            assertEquals(LogType.UPDATE, log.getType());
            assertEquals("old", log.getOriginalValue());
            assertEquals("new", log.getModifiedValue());
        } finally {
            OperationLogContext.clear();
        }
    }

    private void openBatch() {
        when(sessions.openSession(ExecutorType.BATCH)).thenReturn(batch);
        when(batch.getMapper(ExtContractMapper.class)).thenReturn(resources);
        when(batch.getMapper(CommonMapper.class)).thenReturn(updates);
    }

    private BaseResourceSubField value(String id) {
        var value = new BaseResourceSubField("sub", "row", "biz");
        value.setId(id);
        value.setResourceId("contract");
        value.setFieldValue("value-" + id);
        return value;
    }

    private boolean matches(BaseResourceSubField field, String id) {
        return id.equals(field.getId()) && "contract".equals(field.getResourceId())
                && ("value-" + id).equals(field.getFieldValue()) && "sub".equals(field.getRefSubId())
                && "row".equals(field.getRowId()) && "biz".equals(field.getBizId());
    }
}
