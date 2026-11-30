import type { CordysAxios } from '@lib/shared/api/http/Axios';
import { ChangeLogPageUrl } from '@lib/shared/api/requrls/system/log';
import type { ChangeRecordQueryParams } from '@lib/shared/models/changeRecord';
import type { CommonList } from '@lib/shared/models/common';
import type { OperationLogDetail } from '@lib/shared/models/system/log';

export default function useChangeLogApi(CDR: CordysAxios) {
  function getChangeLogPage(formKey: string, data: ChangeRecordQueryParams) {
    const { sourceId, ...params } = data;
    const query = new URLSearchParams();
    if (data.approvalTaskId) query.set('approvalTaskId', data.approvalTaskId);
    if (data.commentMentionId) query.set('commentMentionId', data.commentMentionId);
    return CDR.post<CommonList<OperationLogDetail>>({
      url: `${ChangeLogPageUrl}/${formKey}/${sourceId}/page${query.size ? `?${query.toString()}` : ''}`,
      data: params,
    });
  }

  return {
    getChangeLogPage,
  };
}
