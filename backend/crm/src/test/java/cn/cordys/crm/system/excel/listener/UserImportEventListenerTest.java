package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.dto.BaseTreeNode;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.excel.domain.UserExcelData;
import cn.cordys.crm.system.excel.domain.UserExcelDataCn;
import cn.cordys.crm.system.excel.domain.UserExcelDataUs;
import cn.cordys.crm.system.service.DepartmentService;
import cn.cordys.crm.system.service.OrganizationUserService;
import cn.cordys.excel.utils.ExcelValidateHelper;
import cn.idev.excel.context.AnalysisContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserImportEventListenerTest {
    private final OrganizationUserService users = mock(OrganizationUserService.class);
    private final List<BaseTreeNode> departments = List.of(new BaseTreeNode("root", "总部"));
    private UserCheckEventListener check;
    private UserImportEventListener importer;
    private MockedStatic<Translator> translator;

    @BeforeEach
    void setUp() {
        DepartmentService service = mock(DepartmentService.class);
        when(service.getTree("org")).thenReturn(departments);
        try (var beans = mockStatic(CommonBeanFactory.class)) {
            beans.when(() -> CommonBeanFactory.getBean(OrganizationUserService.class)).thenReturn(users);
            beans.when(() -> CommonBeanFactory.getBean(DepartmentService.class)).thenReturn(service);
            check = new UserCheckEventListener(UserExcelDataCn.class, "org");
            importer = new UserImportEventListener(UserExcelDataUs.class, "operator", "org");
        }
        translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void reportsDatabaseAndBatchDuplicatesInTheSameOrderForBothListeners() {
        String phone = "1".repeat(21);
        when(users.checkPhone(phone)).thenReturn(true);
        when(users.checkEmail("BAD")).thenReturn(true);
        UserExcelData previous = new UserExcelData();
        previous.setPhone(phone);
        previous.setEmail("bad");
        for (UserCheckEventListener listener : List.of(check, importer)) {
            listener.getList().add(previous);
            UserExcelData data = new UserExcelData();
            data.setName("A".repeat(256));
            data.setPhone(phone);
            data.setEmail("BAD");
            data.setDepartment("其他/部门");
            data.setEmployeeId("B".repeat(256));
            data.setPosition("C".repeat(256));
            StringBuilder errors = new StringBuilder();
            listener.validate(data, errors);
            assertEquals("name_length;phone_length;phone.exist;import_phone_validate;phone.repeat" + phone
                    + ";email_format_error;email.exist;email.repeatBAD;top_department_not_exist;"
                    + "employee_length;position_length;", errors.toString());
        }
    }

    @Test
    void onlyImportSkipsBlankContactsAndNormalizesUserProperties() {
        UserExcelData data = new UserExcelData();
        data.setPhone(" ");
        data.setEmail("");
        data.setGender("woman");
        data.setEmployeeType("FORMAL");
        StringBuilder errors = new StringBuilder();
        check.validate(data, errors);
        assertEquals("import_phone_validate;email_format_error;", errors.toString());
        assertNull(data.getDepartment());
        assertEquals("woman", data.getGender());
        assertEquals("FORMAL", data.getEmployeeType());

        StringBuilder importErrors = new StringBuilder();
        importer.validate(data, importErrors);
        assertTrue(importErrors.isEmpty());
        assertEquals("总部", data.getDepartment());
        assertEquals("true", data.getGender());
        assertEquals("formal", data.getEmployeeType());
        verify(users).checkPhone(" ");
        verify(users).checkEmail("");
    }

    @Test
    void missingHeaderInvalidatesPreviouslyReadColumns() {
        AnalysisContext context = mock(AnalysisContext.class);
        importer.invokeHeadMap(new HashMap<>(Map.of(0, "Name")), context);
        assertThrows(NullPointerException.class, () -> importer.invokeHeadMap(null, context));
        GenericException error = assertThrows(GenericException.class,
                () -> importer.invoke(Map.of(0, "Alice"), context));
        assertEquals("user_import_table_header_missing", error.getMessage());
        verifyNoInteractions(users);
    }

    @Test
    void keepsLocalizedHeadersAndAcceptedRowsSeparateAndReportsExcelRowNumber() {
        AnalysisContext context = mock(AnalysisContext.class, RETURNS_DEEP_STUBS);
        when(context.readRowHolder().getRowIndex()).thenReturn(2, 3, 4, 3);
        Map<Integer, String> chinese = new HashMap<>(Map.of(0, "姓名", 1, "手机号", 2, "邮箱", 3, "Name"));
        Map<Integer, String> english = new HashMap<>(Map.of(0, "Name", 1, "Phone", 2, "Email", 3, "姓名"));
        check.invokeHeadMap(chinese, context);
        importer.invokeHeadMap(english, context);
        assertEquals("Name", chinese.get(3));
        assertEquals("姓名", english.get(3));
        Map<Integer, String> row = Map.of(0, "Alice", 1, "13800000000", 2, "alice@example.com");
        try (var validation = mockStatic(ExcelValidateHelper.class, invocation -> "")) {
            check.invoke(row, context);
            verifyNoInteractions(users);
            check.invoke(row, context);
            check.invoke(row, context);
            importer.invoke(row, context);
        }
        assertEquals(1, check.getList().size());
        assertEquals(4, check.getErrList().getFirst().getRowNum());
        assertEquals("number 5 rowerror：phone.repeat13800000000;email.repeatalice@example.com;",
                check.getErrList().getFirst().getErrMsg());
        assertTrue(importer.getErrList().isEmpty());
        assertEquals("Alice", importer.getList().getFirst().getName());
        importer.doAfterAllAnalysed(context);
        assertEquals(1, importer.getSuccessCount());
        assertTrue(importer.getList().isEmpty());
        assertEquals(1, check.getList().size());
    }

    @Test
    void skipsBusinessValidationWhenTheTemplateRejectsARow() {
        UserExcelData data = new UserExcelData();
        data.setPhone("13800000000");
        try (var validation = mockStatic(ExcelValidateHelper.class, invocation -> "required")) {
            importer.processRow(3, data);
        }
        verifyNoInteractions(users);
        assertNull(data.getDepartment());
        assertTrue(importer.getList().isEmpty());
        assertEquals("number 4 rowerror：required", importer.getErrList().getFirst().getErrMsg());
    }

    @Test
    void savesOnlyAboveTheBatchThresholdAndRetainsRowsOnFailure() {
        importer.getList().addAll(Collections.nCopies(999, new UserExcelData()));
        try (var validation = mockStatic(ExcelValidateHelper.class, invocation -> "")) {
            importer.processRow(1002, new UserExcelData());
            verifyNoInteractions(users);
            importer.processRow(1003, new UserExcelData());
        }
        verify(users).saveImportData(anyList(), eq(departments), anyMap(), eq("operator"), eq("org"));
        assertEquals(1001, importer.getSuccessCount());
        assertTrue(importer.getList().isEmpty());

        importer.getList().add(new UserExcelData());
        doThrow(new IllegalStateException()).when(users)
                .saveImportData(anyList(), eq(departments), anyMap(), eq("operator"), eq("org"));
        assertThrows(IllegalStateException.class, () -> importer.doAfterAllAnalysed(null));
        assertEquals(1001, importer.getSuccessCount());
        assertEquals(1, importer.getList().size());
    }
}
