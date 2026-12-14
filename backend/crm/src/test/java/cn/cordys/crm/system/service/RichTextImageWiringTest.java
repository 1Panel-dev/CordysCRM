package cn.cordys.crm.system.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RichTextImageWiringTest {

    @Test
    void startsWhenApprovalPermissionsLeadBackToRichTextImageService() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getDefaultListableBeanFactory().setAllowCircularReferences(false);
            var beans = context.getBeanFactory();
            beans.registerSingleton("extRichTextImageMapper", mock(ExtRichTextImageMapper.class));
            beans.registerSingleton("moduleFormMapper", mock(BaseMapper.class));
            beans.registerSingleton("relatedResourcePermissionService", mock(RelatedResourcePermissionService.class));
            beans.registerSingleton("files", mock(FileCommonService.class));
            beans.registerSingleton("transactionTemplate", mock(TransactionTemplate.class));

            ResourcePermissionService permissions = mock(ResourcePermissionService.class);
            context.registerBean(RichTextImageService.class);
            // 用权限 Bean 的工厂方法模拟审批流经表单服务回到图片服务的启动依赖。
            context.registerBean("resourcePermissionService", FactoryBean.class,
                    () -> new FactoryBean<ResourcePermissionService>() {
                        @Override
                        public ResourcePermissionService getObject() {
                            context.getBean(RichTextImageService.class);
                            return permissions;
                        }

                        @Override
                        public Class<?> getObjectType() {
                            return ResourcePermissionService.class;
                        }
                    });

            context.refresh();

            ModuleForm form = new ModuleForm();
            form.setFormKey(FormKey.CONTRACT.getKey());
            ReflectionTestUtils.invokeMethod(context.getBean(RichTextImageService.class),
                    "checkUploadPermission", form, null, "user", "org");
            verify(permissions).checkPermission(PermissionConstants.CONTRACT_ADD);
        }
    }
}
