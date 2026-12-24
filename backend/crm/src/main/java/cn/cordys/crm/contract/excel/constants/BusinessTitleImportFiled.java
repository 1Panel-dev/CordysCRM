package cn.cordys.crm.contract.excel.constants;

import lombok.Getter;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public enum BusinessTitleImportFiled {

    ID("id", "唯一ID", "ID"),
    NAME("name", "公司名称", "Name"),
    IDENTIFICATION_NUMBER("identificationNumber", "纳税人识别号", "Identification number"),
    OPENING_BANK("openingBank", "开户银行", "Opening bank"),
    BANK_ACCOUNT("bankAccount", "银行账户", "Bank account"),
    REGISTRATION_ADDRESS("registrationAddress", "注册地址", "Registration address"),
    PHONE_NUMBER("phoneNumber", "注册电话", "Phone number"),
    REGISTERED_CAPITAL("registeredCapital", "注册资本", "Registered capital"),
    COMPANY_SIZE("companySize", "公司规模", "Customer size"),
    REGISTRATION_NUMBER("registrationNumber", "工商注册账号", "Registration number"),
    PROVINCE("province", "省", "Province"),
    CITY("city", "市", "City"),
    SCALE("scale", "企业规模", "Scale"),
    INDUSTRY("industry", "国标行业", "Industry"),
    REMARK("remark", "备注", "Remark");

    @Getter
    private final Map<Locale, String> filedLangMap;
    @Getter
    private final String value;

    BusinessTitleImportFiled(String value, String zn, String us) {
        this.filedLangMap = new HashMap<>();
        filedLangMap.put(Locale.SIMPLIFIED_CHINESE, zn);
        filedLangMap.put(Locale.US, us);
        this.value = value;
    }

    public boolean containsHead(String head) {
        return filedLangMap.containsValue(head);
    }

    public static BusinessTitleImportFiled fromHeader(String header) {
        if (header == null) {
            return null;
        }

        for (BusinessTitleImportFiled field : values()) {
            if (field.filedLangMap.containsValue(header)) {
                return field;
            }
        }
        return null;
    }
}
