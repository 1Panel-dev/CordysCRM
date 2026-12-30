export interface AiModelSaveParams {
  id?: string;
  displayName: string;
  modelName?: string;
  provider: string;
  apiUrl?: string;
  apiKey?: string;
  enable: boolean;
  globalDailyLimit?: number;
  userDailyLimit?: number;
  modelParams?: string;
}

export interface AiModelItem extends AiModelSaveParams {
  id: string;
  dailyTotal: number;
  updateUserName: string;
  createUserName: string;
  createTime: number;
  updateTime: number;
}
