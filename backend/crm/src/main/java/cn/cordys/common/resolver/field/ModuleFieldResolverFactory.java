package cn.cordys.common.resolver.field;

import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.dto.field.base.BaseField;

import java.util.HashMap;

/**
 * @author jainxing
 */
public class ModuleFieldResolverFactory {

    private static final HashMap<String, AbstractModuleFieldResolver<?>> resolverMap = new HashMap<>();

    private static final DefaultModuleFieldResolver defaultModuleFieldResolver = new DefaultModuleFieldResolver();

    static {
        resolverMap.put(FieldType.RADIO.name(), new RadioResolver());

        resolverMap.put(FieldType.CHECKBOX.name(), new CheckBoxResolver());

        resolverMap.put(FieldType.INPUT.name(), new TextResolver());
        resolverMap.put(FieldType.TEXTAREA.name(), new TextResolver());
        resolverMap.put(FieldType.RICH_TEXT.name(), new RichTextResolver());

        resolverMap.put(FieldType.INPUT_MULTIPLE.name(), new TextMultipleResolver());

        resolverMap.put(FieldType.DATE_TIME.name(), new DateTimeResolver());

        resolverMap.put(FieldType.INPUT_NUMBER.name(), new NumberResolver());
        resolverMap.put(FieldType.PICTURE.name(), new PictureResolver());

        resolverMap.put(FieldType.SELECT.name(), new SelectResolver());
        resolverMap.put(FieldType.SELECT_MULTIPLE.name(), new SelectMultipleResolver());

        resolverMap.put(FieldType.MEMBER.name(), new MemberResolver());
        resolverMap.put(FieldType.MEMBER_MULTIPLE.name(), new MemberMultipleResolver());

        resolverMap.put(FieldType.DATA_SOURCE.name(), new DatasourceResolver());
        resolverMap.put(FieldType.DATA_SOURCE_MULTIPLE.name(), new DatasourceMultipleResolver());

        resolverMap.put(FieldType.DEPARTMENT.name(), new DepartmentResolver());
        resolverMap.put(FieldType.DEPARTMENT_MULTIPLE.name(), new DepartmentMultipleResolver());

        resolverMap.put(FieldType.LOCATION.name(), new LocationResolver());
        resolverMap.put(FieldType.INDUSTRY.name(), new IndustryResolver());
        resolverMap.put(FieldType.PHONE.name(), new PhoneResolver());
        resolverMap.put(FieldType.ATTACHMENT.name(), new AttachmentFieldResolver());
        resolverMap.put(FieldType.FORMULA.name(), new FormulaResolver());
        resolverMap.put(FieldType.STATISTIC.name(), new StatisticResolver());
    }

    public static AbstractModuleFieldResolver<?> getResolver(String type) {
        var moduleFieldResolver = resolverMap.get(type);
        return moduleFieldResolver == null ? defaultModuleFieldResolver : moduleFieldResolver;
    }

    /**
     * 按字段类型选择解析器。注册表中的解析器必须接受对应字段子类或其父类，默认解析器接受所有字段。
     *
     * @param field 字段定义，其类型标识与实际子类须匹配
     * @param <T> 字段类型
     * @return 对应的字段解析器
     */
    @SuppressWarnings("unchecked")
    public static <T extends BaseField> AbstractModuleFieldResolver<? super T> getFieldResolver(T field) {
        return (AbstractModuleFieldResolver<? super T>) getResolver(field.getType());
    }
}
