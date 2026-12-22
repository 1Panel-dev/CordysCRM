import { FormDesignKeyEnum } from '@lib/shared/enums/formDesignEnum';
import type { RichTextFieldValue } from '@lib/shared/models/richText';

export function readRichText(value: unknown): RichTextFieldValue['doc'] | undefined {
  try {
    const data = (typeof value === 'string' ? JSON.parse(value) : value) as RichTextFieldValue | undefined;
    if (data?.version === 1 && data.doc?.type === 'doc' && Array.isArray(data.doc.content)) {
      return data.doc;
    }
  } catch {
    // 无法解析的字段值交给编辑器按空内容处理。
  }
  return undefined;
}

export function createRichTextFromPlainText(value: unknown): string {
  if (typeof value !== 'string' || !value.trim()) return '';

  // 字段配置中的默认值是多行纯文本，逐行转成段落以保留原有换行和空行。
  const doc: RichTextFieldValue['doc'] = {
    type: 'doc',
    content: value.split(/\r\n?|\n/).map((line) => ({
      type: 'paragraph',
      ...(line ? { content: [{ type: 'text', text: line }] } : {}),
    })),
  };
  return JSON.stringify({ version: 1, doc });
}

// 关联视图和快照视图共享同一份后端表单定义。
const uploadFormKeys: Partial<Record<FormDesignKeyEnum, FormDesignKeyEnum>> = {
  [FormDesignKeyEnum.CUSTOMER_CONTACT]: FormDesignKeyEnum.CONTACT,
  [FormDesignKeyEnum.BUSINESS_CONTACT]: FormDesignKeyEnum.CONTACT,
  [FormDesignKeyEnum.CUSTOMER_OPPORTUNITY]: FormDesignKeyEnum.BUSINESS,
  [FormDesignKeyEnum.CLUE_TRANSITION_CUSTOMER]: FormDesignKeyEnum.CUSTOMER,
  [FormDesignKeyEnum.CUSTOMER_OPEN_SEA]: FormDesignKeyEnum.CUSTOMER,
  [FormDesignKeyEnum.CLUE_POOL]: FormDesignKeyEnum.CLUE,
  [FormDesignKeyEnum.FOLLOW_PLAN]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
  [FormDesignKeyEnum.FOLLOW_PLAN_CLUE]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
  [FormDesignKeyEnum.FOLLOW_PLAN_BUSINESS]: FormDesignKeyEnum.FOLLOW_PLAN_CUSTOMER,
  [FormDesignKeyEnum.FOLLOW_RECORD]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
  [FormDesignKeyEnum.FOLLOW_RECORD_CLUE]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
  [FormDesignKeyEnum.FOLLOW_RECORD_BUSINESS]: FormDesignKeyEnum.FOLLOW_RECORD_CUSTOMER,
  [FormDesignKeyEnum.CONTRACT_SNAPSHOT]: FormDesignKeyEnum.CONTRACT,
  [FormDesignKeyEnum.CONTRACT_CONTRACT_PAYMENT]: FormDesignKeyEnum.CONTRACT_PAYMENT,
  [FormDesignKeyEnum.INVOICE_SNAPSHOT]: FormDesignKeyEnum.INVOICE,
  [FormDesignKeyEnum.CONTRACT_INVOICE]: FormDesignKeyEnum.INVOICE,
  [FormDesignKeyEnum.OPPORTUNITY_QUOTATION_SNAPSHOT]: FormDesignKeyEnum.OPPORTUNITY_QUOTATION,
  [FormDesignKeyEnum.ORDER_SNAPSHOT]: FormDesignKeyEnum.ORDER,
  [FormDesignKeyEnum.CONTRACT_ORDER]: FormDesignKeyEnum.ORDER,
  [FormDesignKeyEnum.CUSTOMER_ORDER]: FormDesignKeyEnum.ORDER,
};

export function getRichTextFormId(formKey: FormDesignKeyEnum, customFormId?: string) {
  return formKey === FormDesignKeyEnum.CUSTOM_FORM ? customFormId : uploadFormKeys[formKey] ?? formKey;
}
