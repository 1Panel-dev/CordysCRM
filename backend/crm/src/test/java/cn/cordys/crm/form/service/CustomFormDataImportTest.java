package cn.cordys.crm.form.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.domain.CustomFormDataField;
import cn.cordys.crm.form.domain.CustomFormDataFieldBlob;
import cn.cordys.crm.form.domain.CustomFormRoleKey;
import cn.cordys.crm.form.dto.request.CustomerFormImportRequest;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.TextAreaField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import cn.idev.excel.FastExcelFactory;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomFormDataImportTest {
    @Mock
    private BaseMapper<CustomFormData> customFormDataMapper;
    @Mock
    private BaseMapper<CustomFormDataField> customFormDataFieldMapper;
    @Mock
    private BaseMapper<CustomFormDataFieldBlob> customFormDataFieldBlobMapper;
    @Mock
    private CustomFormDataFieldService customFormDataFieldService;
    @Mock
    private ModuleFormService moduleFormService;
    @Mock
    private SqlSessionFactory sqlSessionFactory;
    @Mock
    private BaseService baseService;
    @Mock
    private LogService logService;
    @Spy
    @InjectMocks
    private CustomFormDataService service;

    @Test
    void updateWritesOnlyOwnedRowsFieldsAndLogs() {
        doReturn(CustomFormRoleKey.MANAGE_OWN).when(service).getManageDataScope("form", "user", "org");
        when(moduleFormService.getAllFields("form", "org")).thenReturn(List.of(
                field(new InputField(), "INPUT", "标题"), field(new TextAreaField(), "TEXTAREA", "说明")));
        var owned = record("A", "user");
        when(customFormDataMapper.selectByIds(List.of("A", "B"))).thenReturn(List.of(owned, record("B", "other")));
        when(customFormDataMapper.selectByIds(List.of("A"))).thenReturn(List.of(owned));
        var common = mock(CommonMapper.class);
        when(common.checkIdCount(anyString(), eq("custom_form_data"))).thenReturn(1);
        var batch = mock(SqlSession.class);
        var updates = mock(ExtCustomFormDataMapper.class);
        when(sqlSessionFactory.openSession(ExecutorType.BATCH)).thenReturn(batch);
        when(batch.getMapper(ExtCustomFormDataMapper.class)).thenReturn(updates);
        when(batch.getMapper(CommonMapper.class)).thenReturn(common);
        when(sqlSessionFactory.getConfiguration()).thenReturn(new Configuration());
        when(sqlSessionFactory.openSession(ExecutorType.SIMPLE)).thenReturn(mock(SqlSession.class));

        var request = new CustomerFormImportRequest();
        request.setCustomFormId("form");
        request.setImportType("UPDATE");
        var output = new ByteArrayOutputStream();
        FastExcelFactory.write(output).head(List.of(List.of("唯一ID"), List.of("标题"), List.of("说明")))
                .sheet().doWrite(List.of(List.of("A", "甲", "甲说明"), List.of("B", "乙", "乙说明")));
        var file = new MockMultipartFile("file", "data.xlsx", null, output.toByteArray());
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans);
                var context = mockStatic(OperationLogContext.class)) {
            beans.when(() -> CommonBeanFactory.getBean(CommonMapper.class)).thenReturn(common);
            ids.when(IDGenerator::nextStr).thenReturn("1", "2", "3", "4", "5", "6", "7", "8");
            context.when(OperationLogContext::getContext).thenReturn(LogContextInfo.builder().build());
            service.realImport(file, request, "org", "user");
        }

        verify(updates).updateData(argThat(row -> "A".equals(row.getId())));
        // 已有主记录没有这两个扩展字段，更新导入时需补写普通字段和大字段。
        verify(customFormDataFieldMapper).batchInsert(argThat(rows -> rows.size() == 1
                && "A".equals(rows.getFirst().getResourceId()) && "甲".equals(rows.getFirst().getFieldValue())));
        verify(customFormDataFieldBlobMapper).batchInsert(argThat(rows -> rows.size() == 1
                && "A".equals(rows.getFirst().getResourceId()) && "甲说明".equals(rows.getFirst().getFieldValue())));
        verify(logService).batchAdd(argThat(logs -> logs.size() == 1 && "A".equals(logs.getFirst().getResourceId())));
        verifyNoMoreInteractions(updates, logService);
    }

    private BaseField field(BaseField field, String type, String name) {
        field.setId(name);
        field.setType(type);
        field.setName(name);
        field.setReadable(true);
        field.setEditable(true);
        return field;
    }

    private CustomFormData record(String id, String owner) {
        var row = new CustomFormData();
        row.setId(id);
        row.setOwner(owner);
        return row;
    }
}
