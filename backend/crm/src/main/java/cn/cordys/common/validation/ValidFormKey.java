package cn.cordys.common.validation;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.ValueEnum;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.service.ModuleFormService;
import jakarta.annotation.Resource;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import org.apache.commons.lang3.StringUtils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 校验标准表单标识或当前组织的自定义表单 ID。必填字段需搭配 {@code @NotBlank}。
 */
@Target({ ElementType.FIELD, ElementType.PARAMETER })
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidFormKey.Validator.class)
public @interface ValidFormKey {

    /**
     * 默认支持所有标准表单，业务模块可以指定枚举缩小范围。
     */
    Class<? extends ValueEnum<String>> enumClass() default FormKey.class;

    String message() default "{module.form.illegal}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidFormKey, String> {

        @Resource
        private ModuleFormService moduleFormService;

        private Set<String> allowedKeys;

        @Override
        public void initialize(ValidFormKey annotation) {
            allowedKeys = Arrays.stream(annotation.enumClass().getEnumConstants())
                    .map(ValueEnum::getValue)
                    .collect(Collectors.toUnmodifiableSet());
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (StringUtils.isBlank(value)) {
                return true;
            }
            FormKey formKey = FormKey.ofKey(value);
            if (formKey != null) {
                return formKey.getKey().equals(value) && allowedKeys.contains(value);
            }
            // 业务枚举里的非标准占位值不能代替真实的自定义表单 ID。
            if (allowedKeys.contains(value)) {
                return false;
            }
            String organizationId = OrganizationContext.getOrganizationId();
            return StringUtils.isNotBlank(organizationId)
                    && moduleFormService.isCustomFormInOrganization(value, organizationId);
        }
    }
}
