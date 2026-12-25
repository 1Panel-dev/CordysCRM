import { useI18n } from '../hooks/useI18n';

export const richTextImageTypes = [
  'image/jpeg',
  'image/png',
  'image/gif',
  'image/bmp',
  'image/webp',
  'image/x-icon',
  'image/vnd.microsoft.icon'
];

export function uploadSizeLimit(size: number, unit = 'MB') {
  return { label: `${size} ${unit}`, bytes: size * (unit === 'KB' ? 1024 : 1024 * 1024) };
}

type UploadRules =
  | { kind: 'attachment'; extensions: string[]; sizeLimit: ReturnType<typeof uploadSizeLimit>; maxCount: number }
  | { kind: 'picture'; sizeMb: number; maxCount: number; mimeSubtypes?: string[] }
  | { kind: 'richText'; sizeMb: number; imageTypes: string[] };

function matchesType(file: File, rules: UploadRules) {
  if (rules.kind === 'picture') return !rules.mimeSubtypes || rules.mimeSubtypes.includes(file.type.split('/')[1]);
  if (rules.kind === 'richText') return rules.imageTypes.includes(file.type);
  if (!rules.extensions.length || (rules.extensions.length === 1 && rules.extensions[0] === '*/*')) return true;
  const extension = file.name.split('.').pop();
  return !!file.type && rules.extensions.includes(`.${extension}`);
}

export function createUploadBatch(rules: UploadRules, existingNames: string[] = []) {
  const names = new Set(existingNames);
  const sizeLimit = rules.kind === 'attachment' ? rules.sizeLimit : uploadSizeLimit(rules.sizeMb);
  const maxCount = rules.kind === 'richText' ? Infinity : rules.maxCount;
  let remaining = maxCount - existingNames.length;
  const errors = new Set<'duplicate' | 'invalidType' | 'oversized' | 'tooMany'>();

  function acceptFile(file: File) {
    if (rules.kind === 'picture' && remaining <= 0) return false;
    const duplicate = names.has(file.name);
    const invalidType = !matchesType(file, rules);
    const oversized = file.size > sizeLimit.bytes;
    if (duplicate) errors.add('duplicate');
    if (invalidType) errors.add('invalidType');
    if (oversized) errors.add('oversized');
    if (duplicate || invalidType || oversized) return false;
    // 仅附件提示数量超限，图片按剩余名额截取，富文本不限制张数。
    if (remaining <= 0) {
      errors.add('tooMany');
      return false;
    }
    remaining -= 1;
    return true;
  }

  function getWarning() {
    if (!errors.size) return '';
    const { t } = useI18n();
    const reasons = [];
    if (errors.has('duplicate')) reasons.push(t('uploadValidation.duplicate'));
    if (errors.has('invalidType')) reasons.push(t('uploadValidation.invalidType'));
    if (errors.has('oversized')) reasons.push(t('uploadValidation.oversized', { size: sizeLimit.label }));
    if (errors.has('tooMany')) reasons.push(t('uploadValidation.tooMany', { count: maxCount }));
    return t('uploadValidation.warning', { reasons: reasons.join(t('uploadValidation.separator')) });
  }

  return { acceptFile, getWarning };
}

export type UploadBatch = ReturnType<typeof createUploadBatch>;
