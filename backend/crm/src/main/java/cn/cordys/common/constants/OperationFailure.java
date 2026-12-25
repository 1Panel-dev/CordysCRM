package cn.cordys.common.constants;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;

/**
 * 为原先只返回通用错误码的业务校验提供稳定原因。枚举名属于接口契约，不随界面语言变化。
 */
public enum OperationFailure {
    CONTRACT_HAS_PAYMENT,
    CONTRACT_HAS_INVOICE,
    FORM_CONFIG_REQUIRED,
    AMOUNT_EXCEEDS_LIMIT,
    RESOURCE_NOT_FOUND,
    OPERATION_FORBIDDEN,
    APPROVAL_ALREADY_PROCESSED,
    APPROVAL_NOT_OWNER,
    APPROVAL_REJECTED,
    DUPLICATE_VALUE,
    FIELD_NOT_FOUND,
    FIELD_NOT_EDITABLE,
    FIELD_WRITE_UNCONFIRMED,
    CAPACITY_EXCEEDED,
    RESOURCE_REFERENCED,
    POOL_RESOURCE_OCCUPIED,
    RESOURCE_FROZEN,
    RESOURCE_NOT_FROZEN,
    DAILY_LIMIT_EXCEEDED,
    APPROVAL_REVOKE_FORBIDDEN,
    APPROVAL_RETURN_FORBIDDEN,
    INVALID_FORM,
    INVALID_AMOUNT;

    /**
     * 在原校验失败处使用，保留各模块原有的翻译键和参数。
     */
    public GenericException exception(String key, Object... args) {
        String message = args.length == 0 ? Translator.get(key) : Translator.getWithArgs(key, args);
        return GenericException.withReason(this, message);
    }
}
