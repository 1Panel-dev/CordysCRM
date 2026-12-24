import { computed, ref, watch } from 'vue';

import { useI18n } from '../../hooks/useI18n';
import type { AgentChatConfirmData, AgentChatConfirmRequest } from '../../models/ai';

const entityNames = new Map([
  ['account', 'customer'],
  ['customer', 'customer'],
  ['contact', 'contact'],
  ['opportunity', 'opportunity'],
  ['lead', 'lead'],
  ['clue', 'lead'],
  ['follow-record', 'followRecord'],
  ['follow-plan', 'followPlan'],
  ['contract', 'contract'],
  ['order', 'order'],
  ['quotation', 'quotation'],
  ['price', 'price'],
  ['invoice', 'invoice'],
  ['product', 'product'],
  ['contract-payment-plan', 'paymentPlan'],
  ['contract-payment-record', 'paymentRecord'],
]);

export default function useAiConfirmation(dialog: () => AgentChatConfirmData) {
  const { t } = useI18n();
  const title = computed(() => {
    if (dialog().confirmation) return t('aiChat.confirmTitle');
    const entity = entityNames.get(dialog().module ?? '');
    return entity ? t('aiChat.createDetails', { name: t(`aiChat.entity.${entity}`) }) : t('aiChat.questionTitle');
  });
  const confirmItems = computed(() => dialog().items ?? []);
  const singleValues = ref<string[]>([]);
  const multipleValues = ref<string[][]>([]);
  const textValues = ref<string[]>([]);
  const page = ref(0);
  const query = ref('');
  const question = computed(() => confirmItems.value[page.value]);
  const multiple = computed(() => question.value?.selectionType === 'MULTIPLE');
  const reviewing = computed(() => page.value > 0 && page.value === confirmItems.value.length);
  const searchable = computed(() => !question.value?.textInput && (question.value?.options?.length ?? 0) > 8);
  const visibleOptions = computed(() => {
    const options = question.value?.options ?? [];
    const match = query.value.trim().toLowerCase();
    if (!match) return options;
    return options.filter(({ label, description }) =>
      [label, description].some((s) => s?.toLowerCase().includes(match))
    );
  });
  watch(question, () => {
    query.value = '';
  });

  // 追问回答可能直接授权创建。必须由用户主动选择，不预填第一个选项。
  watch(
    () => dialog().dialogId,
    () => {
      page.value = 0;
      singleValues.value = confirmItems.value.map(() => '');
      multipleValues.value = confirmItems.value.map(() => []);
      textValues.value = confirmItems.value.map(() => '');
    },
    { immediate: true }
  );

  function valueAt(index: number) {
    const item = confirmItems.value[index];
    if (item.textInput) return textValues.value[index]?.trim();
    return item.selectionType === 'MULTIPLE' ? multipleValues.value[index] : singleValues.value[index];
  }

  function answerLabels(index: number) {
    const answer = valueAt(index);
    if (!answer) return [];
    const item = confirmItems.value[index];
    if (item.textInput) return [String(answer)];
    const values = Array.isArray(answer) ? answer : [answer];
    return values.map((value) => item.options?.find((option) => option.value === value)?.label ?? value);
  }

  const response = computed<AgentChatConfirmRequest | undefined>(() => {
    if (!confirmItems.value.length) return undefined;
    if (dialog().confirmation) return { outcome: 'CONFIRMED', answers: {} };

    const entries = confirmItems.value.map((item, index) => [item.prompt, valueAt(index)] as const);
    if (entries.some(([prompt, answer]) => !prompt || !answer?.length)) return undefined;

    return { outcome: 'ANSWERED', answers: Object.fromEntries(entries) };
  });

  const answered = computed(() => !!question.value && !!valueAt(page.value)?.length);
  const willReview = computed(() => !!response.value || page.value + 1 === confirmItems.value.length);
  function advance() {
    if (answered.value) page.value = willReview.value ? confirmItems.value.length : page.value + 1;
  }

  return {
    title,
    confirmItems,
    singleValues,
    multipleValues,
    textValues,
    response,
    page,
    question,
    multiple,
    reviewing,
    answered,
    willReview,
    advance,
    answerLabels,
    query,
    searchable,
    visibleOptions,
  };
}
