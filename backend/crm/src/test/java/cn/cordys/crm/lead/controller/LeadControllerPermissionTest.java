package cn.cordys.crm.lead.controller;

import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.customer.dto.request.LeadTransformRequest;
import cn.cordys.crm.system.dto.request.PoolReasonRequest;
import io.swagger.v3.core.converter.ModelConverters;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadControllerPermissionTest {

    @Test
    void transformKeepsPublishedSchemaAndPermissionTarget() throws NoSuchMethodException {
        var request = JSON.parseObject("""
                {"clueId":"lead-1"}
                """, LeadTransformRequest.class);
        assertEquals("lead-1", request.getClueId());
        var schema = ModelConverters.getInstance().read(LeadTransformRequest.class).get("ClueTransformRequest");
        assertNotNull(schema);
        assertTrue(schema.getProperties().containsKey("clueId"));

        var method = LeadController.class.getDeclaredMethod("transform", LeadTransformRequest.class);
        var permission = method.getAnnotation(CsPermission.class);
        assertEquals("CLUE_MANAGEMENT:UPDATE", permission.value());
        assertEquals("clue", permission.formType());
        assertEquals("{#request.clueId}", permission.resourceId());
    }

    @Test
    void singleLeadMoveShouldUseLeadRecyclePermission() throws NoSuchMethodException {
        var method = LeadController.class.getDeclaredMethod("toPool", PoolReasonRequest.class);
        var permission = method.getAnnotation(CsPermission.class);

        assertNotNull(permission);
        assertEquals(PermissionConstants.LEAD_MANAGEMENT_RECYCLE, permission.value());
    }

    @Test
    void transitionCustomerListShouldCheckLeadResourceReadPermission() throws NoSuchMethodException {
        var method = LeadController.class.getDeclaredMethod("transitionCustomerList", String.class);
        var permission = method.getAnnotation(CsPermission.class);
        var mapping = method.getAnnotation(GetMapping.class);

        assertNotNull(permission);
        assertEquals(PermissionConstants.LEAD_MANAGEMENT_READ, permission.value());
        assertEquals("{#id}", permission.resourceId());
        assertEquals(FormKeyConstants.LEAD, permission.formType());
        assertNotNull(mapping);
        assertEquals("/transition/account/list/{id}", mapping.value()[0]);
    }
}
