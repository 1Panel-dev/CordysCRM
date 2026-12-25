import { type AiAnswerSource, aiEntityTypes } from '../../models/ai';

const sourceTypes = new Set<string>(aiEntityTypes);
const recordId = /^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$/;

function isAnswerSource(value: unknown): value is AiAnswerSource {
  return (
    !!value &&
    typeof value === 'object' &&
    Object.keys(value).length === 2 &&
    'type' in value &&
    typeof value.type === 'string' &&
    sourceTypes.has(value.type) &&
    'id' in value &&
    typeof value.id === 'string' &&
    recordId.test(value.id)
  );
}

// 引用编号对应原数组位置，任一项不合法时整批弃用，不能截断、去重或跳过单项。
export default function parseAnswerSources(value: unknown): AiAnswerSource[] | undefined {
  if (!Array.isArray(value) || !value.length || value.length > 10) return undefined;
  return value.every(isAnswerSource) ? value : undefined;
}
