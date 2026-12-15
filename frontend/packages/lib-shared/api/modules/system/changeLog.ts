import type { CordysAxios } from '@lib/shared/api/http/Axios';
import { ChangeLogListUrl } from '@lib/shared/api/requrls/system/log';
import type { ChangeRecordQueryParams } from '@lib/shared/models/changeRecord';
import type { OperationLogDetail } from '@lib/shared/models/system/log';

export default function useChangeLogApi(CDR: CordysAxios) {
  function getChangeLogList(formKey: string, data: ChangeRecordQueryParams) {
    const { sourceId } = data;
    const query = new URLSearchParams();
    if (data.approvalTaskId) query.set('approvalTaskId', data.approvalTaskId);
    if (data.approvalInstanceId) query.set('approvalInstanceId', data.approvalInstanceId);
    if (data.commentMentionId) query.set('commentMentionId', data.commentMentionId);
    return CDR.post<OperationLogDetail[]>({
      url: `${ChangeLogListUrl}/${formKey}/${sourceId}/list${query.size ? `?${query.toString()}` : ''}`,
    });
  }

  return {
    getChangeLogList,
  };
}
