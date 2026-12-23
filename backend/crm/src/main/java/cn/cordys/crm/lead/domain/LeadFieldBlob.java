package cn.cordys.crm.lead.domain;

import cn.cordys.common.domain.BaseResourceField;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * 线索自定义属性大文本
 *
 * @author jianxing
 */
@Data
@Table(name = "clue_field_blob")
public class LeadFieldBlob extends BaseResourceField {
}
