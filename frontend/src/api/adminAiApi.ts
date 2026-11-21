import { apiFetch } from './authApi';

export interface DailyFeatureUsage {
  date: string;
  feature: string;
  callCount: number;
  inputTokens: number;
  outputTokens: number;
}

export interface AiUsageSummary {
  totalCalls: number;
  totalInputTokens: number;
  totalOutputTokens: number;
  callsByFeature: Record<string, number>;
  inputTokensByFeature: Record<string, number>;
  outputTokensByFeature: Record<string, number>;
}

export interface AdminAiUsageResponse {
  activeProvider: string;
  configuredLimits: {
    chatbotPerDay: number;
    mistakeExplanationPerDay: number;
    studyAdviceMinIntervalMinutes: number;
  };
  summary: AiUsageSummary;
  dailyUsage: DailyFeatureUsage[];
  callsToday: number;
  dailyCap: number;
  dailyCapTimezone: string;
}

export interface AiStatusResponse {
  available: boolean;
  provider: 'mock' | 'live';
  studentFeaturesEnabled?: boolean;
}

export async function getAdminAiUsage(from?: string, to?: string): Promise<AdminAiUsageResponse> {
  const query = new URLSearchParams();
  if (from) query.set('from', from);
  if (to) query.set('to', to);
  const qs = query.toString();
  return apiFetch<AdminAiUsageResponse>(`/api/admin/ai-usage${qs ? `?${qs}` : ''}`);
}

export async function getAiStatus(): Promise<AiStatusResponse> {
  return apiFetch<AiStatusResponse>('/api/ai/status');
}
