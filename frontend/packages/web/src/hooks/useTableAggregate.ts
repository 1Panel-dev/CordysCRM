import { isEqual } from 'lodash-es';

import type { AggregateField, AggregateValues, TableStatisticResponse } from '@lib/shared/models/common';

export default function useTableAggregate(
  amountFieldId: string,
  fetchStatistic: (fields: AggregateField[]) => Promise<Partial<TableStatisticResponse> | undefined>
) {
  const aggregateValues = ref<AggregateValues>({});
  let fields: AggregateField[] = [];
  let latestRequest = 0;

  async function getStatistic() {
    const request = ++latestRequest;
    aggregateValues.value = {};
    if (!fields.length) return;
    try {
      const result = await fetchStatistic(fields);
      if (request !== latestRequest || !result) return;
      aggregateValues.value = result.aggregateValues ?? {
        [amountFieldId]: { SUM: result.amount, AVG: result.averageAmount },
      };
    } catch (error) {
      // eslint-disable-next-line no-console
      console.error(error);
    }
  }

  function setAggregateFields(next: AggregateField[]) {
    if (isEqual(fields, next)) return;
    fields = next;
    getStatistic();
  }

  return { aggregateValues, getStatistic, setAggregateFields };
}
