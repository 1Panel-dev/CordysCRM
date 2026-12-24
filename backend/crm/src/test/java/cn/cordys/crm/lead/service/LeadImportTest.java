package cn.cordys.crm.lead.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.lead.dto.request.LeadPoolImportRequest;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import cn.idev.excel.FastExcelFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LeadImportTest {

    @Test
    void bothImportsUseTheExistingSerialCounter() {
        var name = new InputField();
        name.setId("name");
        name.setType("INPUT");
        name.setName("公司名称");
        name.setInternalKey("clueName");
        name.setBusinessKey("name");
        name.setReadable(true);
        var serial = new SerialNumberField();
        serial.setId("number");
        serial.setName("线索编号");
        serial.setType("SERIAL_NUMBER");
        serial.setSerialNumberRules(List.of("L", "yyyy", "4"));

        var forms = mock(ModuleFormService.class);
        when(forms.getAllFields("clue", "org")).thenReturn(new ArrayList<>(List.of(name, serial)));
        var leads = new LeadService();
        var pool = new PoolLeadService();
        for (Object service : List.of(leads, pool)) {
            ReflectionTestUtils.setField(service, "moduleFormService", forms);
            ReflectionTestUtils.setField(service, "approvalFlowService", mock(ApprovalFlowService.class));
            ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
            ReflectionTestUtils.setField(service, "leadMapper", mock(BaseMapper.class));
            ReflectionTestUtils.setField(service, "leadFieldMapper", mock(BaseMapper.class));
            ReflectionTestUtils.setField(service, "leadFieldBlobMapper", mock(BaseMapper.class));
        }

        var output = new ByteArrayOutputStream();
        FastExcelFactory.write(output).head(List.of(List.of("公司名称"))).sheet().doWrite(List.of(List.of("示例公司")));
        var file = new MockMultipartFile("file", "leads.xlsx", null, output.toByteArray());
        var request = new LeadPoolImportRequest();
        request.setImportType("ADD");
        request.setPoolId("pool");
        var numbers = mock(SerialNumGenerator.class);
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans)) {
            beans.when(() -> CommonBeanFactory.getBean(SerialNumGenerator.class)).thenReturn(numbers);
            ids.when(IDGenerator::nextStr).thenReturn("1", "2", "3", "4", "5", "6");
            when(numbers.generateByRules(serial.getSerialNumberRules(), "org", "clue"))
                    .thenReturn("L20260001", "L20260002");
            assertEquals(1, leads.realImport(file, request, "org", "user").getSuccessCount());
            assertEquals(1, pool.realImport(file, request, "org", "user").getSuccessCount());
            verify(numbers, times(2)).generateByRules(serial.getSerialNumberRules(), "org", "clue");
        }
    }
}
