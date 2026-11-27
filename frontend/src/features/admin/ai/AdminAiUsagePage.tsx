import { useState, useEffect, useCallback } from 'react';
import {
  getAdminAiUsage,
  getAiStatus,
  type AdminAiUsageResponse,
  type AiStatusResponse,
  type DailyFeatureUsage,
} from '../../../api/adminAiApi';
import { PageHeader } from '../../../components/layout/PageHeader';
import {
  Sparkles,
  Activity,
  Calendar,
  RefreshCw,
  Zap,
  Cpu,
  Hash,
  MessageSquare,
  HelpCircle,
  Compass,
  FileQuestion,
  AlertCircle,
  Loader2,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
} from 'recharts';

export default function AdminAiUsagePage() {
  const getDefaultDates = () => {
    const today = new Date();
    const thirtyDaysAgo = new Date();
    thirtyDaysAgo.setDate(today.getDate() - 30);
    return {
      to: today.toISOString().split('T')[0],
      from: thirtyDaysAgo.toISOString().split('T')[0],
    };
  };

  const [dateRange, setDateRange] = useState(getDefaultDates);
  const [data, setData] = useState<AdminAiUsageResponse | null>(null);
  const [aiStatus, setAiStatus] = useState<AiStatusResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    getAiStatus().then(setAiStatus).catch(() => {});
  }, []);

  const fetchUsage = useCallback(async () => {
    try {
      setLoading(true);
      setError(null);
      const res = await getAdminAiUsage(dateRange.from, dateRange.to);
      setData(res);
    } catch (err) {
      console.error('Failed to load AI usage metrics:', err);
      setError(err instanceof Error ? err.message : 'Failed to fetch AI usage report.');
    } finally {
      setLoading(false);
    }
  }, [dateRange.from, dateRange.to]);

  useEffect(() => {
    fetchUsage();
  }, [fetchUsage]);

  const handleQuickRange = (days: number) => {
    const today = new Date();
    const past = new Date();
    past.setDate(today.getDate() - days);
    setDateRange({
      to: today.toISOString().split('T')[0],
      from: past.toISOString().split('T')[0],
    });
  };

  // Prepare chart dataset by pivoting daily records into { date, CHATBOT: n, MISTAKE_EXPLANATION: n, ... }
  const chartData = (() => {
    if (!data?.dailyUsage || data.dailyUsage.length === 0) return [];

    const grouped: Record<string, Record<string, number>> = {};
    for (const item of data.dailyUsage) {
      if (!grouped[item.date]) {
        grouped[item.date] = { date: item.date as unknown as number };
      }
      grouped[item.date][item.feature] =
        (grouped[item.date][item.feature] || 0) + item.callCount;
    }

    return Object.values(grouped).sort((a, b) =>
      String(a.date).localeCompare(String(b.date))
    );
  })();

  const isMock = data?.activeProvider?.toLowerCase() === 'mock';

  return (
    <div className="space-y-6">
      <PageHeader
        title={
          <span className="flex items-center gap-2">
            AI Usage & Audit
          </span>
        }
        description="Monitor platform AI token consumption, daily request volumes by feature, and provider status."
        breadcrumb={[
          { label: 'Admin', path: '/admin' },
          { label: 'AI Usage' },
        ]}
        action={
          <div className="flex items-center gap-3">
            {data && (
              <span
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full text-xs font-semibold border ${
                  isMock
                    ? 'bg-amber-500/10 text-amber-500 border-amber-500/20'
                    : 'bg-emerald-500/10 text-emerald-500 border-emerald-500/20'
                }`}
              >
                {isMock ? (
                  <>
                    <Sparkles size={13} /> Mock provider
                  </>
                ) : (
                  <>
                    <Activity size={13} /> Live provider ({data.activeProvider})
                  </>
                )}
              </span>
            )}
            <button
              onClick={fetchUsage}
              disabled={loading}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-border text-sm font-medium hover:bg-muted transition disabled:opacity-50"
            >
              <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
              Refresh
            </button>
          </div>
        }
      />

      {/* Globally Disabled Warning Banner */}
      {aiStatus && !aiStatus.available && (
        <div className="p-4 rounded-2xl border border-rose-500/30 bg-rose-500/10 text-rose-700 dark:text-rose-300 flex items-center gap-3 text-xs font-semibold shadow-xs">
          <AlertCircle size={18} className="shrink-0 text-rose-600 dark:text-rose-400" />
          <span>AI is disabled — AI features are globally disabled (AI_ENABLED=false). No AI calls will be made.</span>
        </div>
      )}

      {/* Date Range Filter Bar */}
      <div className="bg-card border border-border rounded-xl p-4 flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-2 text-sm text-muted-foreground">
            <Calendar size={16} />
            <span>Date Range:</span>
          </div>
          <div className="flex items-center gap-2">
            <input
              type="date"
              value={dateRange.from}
              onChange={(e) => setDateRange((prev) => ({ ...prev, from: e.target.value }))}
              className="px-3 py-1.5 text-sm rounded-lg border border-border bg-background focus:outline-none focus:ring-1 focus:ring-primary"
            />
            <span className="text-muted-foreground text-sm">to</span>
            <input
              type="date"
              value={dateRange.to}
              onChange={(e) => setDateRange((prev) => ({ ...prev, to: e.target.value }))}
              className="px-3 py-1.5 text-sm rounded-lg border border-border bg-background focus:outline-none focus:ring-1 focus:ring-primary"
            />
          </div>
        </div>

        <div className="flex items-center gap-2">
          <button
            onClick={() => handleQuickRange(7)}
            className="px-2.5 py-1 text-xs rounded-md border border-border hover:bg-muted transition font-medium"
          >
            Last 7 days
          </button>
          <button
            onClick={() => handleQuickRange(30)}
            className="px-2.5 py-1 text-xs rounded-md border border-border hover:bg-muted transition font-medium"
          >
            Last 30 days
          </button>
          <button
            onClick={() => handleQuickRange(90)}
            className="px-2.5 py-1 text-xs rounded-md border border-border hover:bg-muted transition font-medium"
          >
            Last 90 days
          </button>
        </div>
      </div>

      {error && (
        <div className="p-4 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive flex items-center gap-3">
          <AlertCircle size={18} />
          <span className="text-sm font-medium">{error}</span>
        </div>
      )}

      {loading && !data && (
        <div className="py-16 flex flex-col items-center justify-center gap-3 text-muted-foreground">
          <Loader2 size={32} className="animate-spin text-primary" />
          <p className="text-sm">Loading AI usage metrics...</p>
        </div>
      )}

      {data && (
        <>
          {/* Summary Metric Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
            <div className="bg-card border border-border rounded-xl p-5 space-y-2">
              <div className="flex items-center justify-between text-muted-foreground">
                <span className="text-xs font-semibold uppercase tracking-wider">Calls Today</span>
                <Activity size={16} className="text-violet-500" />
              </div>
              <div className="text-2xl font-bold tracking-tight text-violet-600 dark:text-violet-400">
                {data.callsToday ?? 0} {data.dailyCap > 0 ? `/ ${data.dailyCap}` : ''}
              </div>
              <p className="text-xs text-muted-foreground">
                {data.dailyCap > 0
                  ? `Resets midnight ${data.dailyCapTimezone || 'PT'}`
                  : 'Unlimited daily cap'}
              </p>
            </div>

            <div className="bg-card border border-border rounded-xl p-5 space-y-2">
              <div className="flex items-center justify-between text-muted-foreground">
                <span className="text-xs font-semibold uppercase tracking-wider">Total Calls</span>
                <Hash size={16} className="text-primary" />
              </div>
              <div className="text-2xl font-bold tracking-tight">
                {data.summary.totalCalls.toLocaleString()}
              </div>
              <p className="text-xs text-muted-foreground">All features combined in range</p>
            </div>

            <div className="bg-card border border-border rounded-xl p-5 space-y-2">
              <div className="flex items-center justify-between text-muted-foreground">
                <span className="text-xs font-semibold uppercase tracking-wider">Input Tokens</span>
                <Cpu size={16} className="text-sky-500" />
              </div>
              <div className="text-2xl font-bold tracking-tight text-sky-500">
                {data.summary.totalInputTokens.toLocaleString()}
              </div>
              <p className="text-xs text-muted-foreground">Prompt & context tokens</p>
            </div>

            <div className="bg-card border border-border rounded-xl p-5 space-y-2">
              <div className="flex items-center justify-between text-muted-foreground">
                <span className="text-xs font-semibold uppercase tracking-wider">Output Tokens</span>
                <Zap size={16} className="text-amber-500" />
              </div>
              <div className="text-2xl font-bold tracking-tight text-amber-500">
                {data.summary.totalOutputTokens.toLocaleString()}
              </div>
              <p className="text-xs text-muted-foreground">Model completion tokens</p>
            </div>

            <div className="bg-card border border-border rounded-xl p-5 space-y-2">
              <div className="flex items-center justify-between text-muted-foreground">
                <span className="text-xs font-semibold uppercase tracking-wider">Total Tokens</span>
                <Sparkles size={16} className="text-emerald-500" />
              </div>
              <div className="text-2xl font-bold tracking-tight text-emerald-500">
                {(data.summary.totalInputTokens + data.summary.totalOutputTokens).toLocaleString()}
              </div>
              <p className="text-xs text-muted-foreground">Combined token volume</p>
            </div>
          </div>

          {/* Breakdown per feature cards */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
            <div className="bg-card border border-border rounded-xl p-4 flex items-center gap-3">
              <div className="p-2.5 rounded-lg bg-blue-500/10 text-blue-500">
                <MessageSquare size={18} />
              </div>
              <div>
                <div className="text-xs text-muted-foreground">Chatbot</div>
                <div className="text-lg font-semibold">
                  {(data.summary.callsByFeature['CHATBOT'] || 0).toLocaleString()}
                </div>
                <div className="text-[11px] text-muted-foreground">
                  Limit: {data.configuredLimits.chatbotPerDay}/day
                </div>
              </div>
            </div>

            <div className="bg-card border border-border rounded-xl p-4 flex items-center gap-3">
              <div className="p-2.5 rounded-lg bg-purple-500/10 text-purple-500">
                <HelpCircle size={18} />
              </div>
              <div>
                <div className="text-xs text-muted-foreground">Mistake Explanations</div>
                <div className="text-lg font-semibold">
                  {(data.summary.callsByFeature['MISTAKE_EXPLANATION'] || 0).toLocaleString()}
                </div>
                <div className="text-[11px] text-muted-foreground">
                  Limit: {data.configuredLimits.mistakeExplanationPerDay}/day
                </div>
              </div>
            </div>

            <div className="bg-card border border-border rounded-xl p-4 flex items-center gap-3">
              <div className="p-2.5 rounded-lg bg-emerald-500/10 text-emerald-500">
                <Compass size={18} />
              </div>
              <div>
                <div className="text-xs text-muted-foreground">Study Advice</div>
                <div className="text-lg font-semibold">
                  {(data.summary.callsByFeature['STUDY_ADVICE'] || 0).toLocaleString()}
                </div>
                <div className="text-[11px] text-muted-foreground">
                  Interval: {data.configuredLimits.studyAdviceMinIntervalMinutes}m
                </div>
              </div>
            </div>

            <div className="bg-card border border-border rounded-xl p-4 flex items-center gap-3">
              <div className="p-2.5 rounded-lg bg-amber-500/10 text-amber-500">
                <FileQuestion size={18} />
              </div>
              <div>
                <div className="text-xs text-muted-foreground">Question Gen</div>
                <div className="text-lg font-semibold">
                  {(data.summary.callsByFeature['QUESTION_GENERATION'] || 0).toLocaleString()}
                </div>
                <div className="text-[11px] text-muted-foreground">Admin only (unlimited)</div>
              </div>
            </div>
          </div>

          {/* Bar Chart Section */}
          <div className="bg-card border border-border rounded-xl p-5 space-y-4">
            <h2 className="text-base font-semibold text-foreground">Daily Request Volume by Feature</h2>
            {chartData.length === 0 ? (
              <div className="py-12 text-center text-sm text-muted-foreground">
                No AI calls recorded during this time range.
              </div>
            ) : (
              <div className="h-72 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={chartData} margin={{ top: 10, right: 10, left: -20, bottom: 0 }}>
                    <CartesianGrid strokeDasharray="3 3" opacity={0.15} />
                    <XAxis
                      dataKey="date"
                      tick={{ fontSize: 11 }}
                      tickFormatter={(val) => val.slice(5)}
                    />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: 'var(--card)',
                        borderColor: 'var(--border)',
                        borderRadius: '0.5rem',
                        fontSize: '12px',
                      }}
                    />
                    <Legend wrapperStyle={{ fontSize: '12px', paddingTop: '10px' }} />
                    <Bar dataKey="CHATBOT" name="Chatbot" fill="#3b82f6" stackId="a" />
                    <Bar dataKey="MISTAKE_EXPLANATION" name="Mistake Explanation" fill="#a855f7" stackId="a" />
                    <Bar dataKey="STUDY_ADVICE" name="Study Advice" fill="#10b981" stackId="a" />
                    <Bar dataKey="QUESTION_GENERATION" name="Question Gen" fill="#f59e0b" stackId="a" />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </div>

          {/* Detailed Daily Breakdown Table */}
          <div className="bg-card border border-border rounded-xl overflow-hidden space-y-0">
            <div className="p-5 border-b border-border flex items-center justify-between">
              <h2 className="text-base font-semibold text-foreground">Daily Usage Logs</h2>
              <span className="text-xs text-muted-foreground">
                {data.dailyUsage.length} daily feature record{data.dailyUsage.length === 1 ? '' : 's'}
              </span>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-muted/50 border-b border-border text-xs uppercase font-medium text-muted-foreground">
                  <tr>
                    <th className="px-5 py-3">Date</th>
                    <th className="px-5 py-3">Feature</th>
                    <th className="px-5 py-3 text-right">Calls</th>
                    <th className="px-5 py-3 text-right">Input Tokens</th>
                    <th className="px-5 py-3 text-right">Output Tokens</th>
                    <th className="px-5 py-3 text-right">Total Tokens</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {data.dailyUsage.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="px-5 py-8 text-center text-muted-foreground">
                        No activity found in the selected date range.
                      </td>
                    </tr>
                  ) : (
                    data.dailyUsage.map((row: DailyFeatureUsage, idx: number) => {
                      const featureLabel =
                        row.feature === 'MISTAKE_EXPLANATION'
                          ? 'Mistake Explanation'
                          : row.feature === 'STUDY_ADVICE'
                          ? 'Study Advice'
                          : row.feature === 'QUESTION_GENERATION'
                          ? 'Question Generation'
                          : 'Chatbot';

                      return (
                        <tr key={idx} className="hover:bg-muted/30 transition">
                          <td className="px-5 py-3 font-medium text-foreground">{row.date}</td>
                          <td className="px-5 py-3">
                            <span className="inline-flex items-center px-2 py-0.5 rounded text-xs font-medium bg-muted text-foreground">
                              {featureLabel}
                            </span>
                          </td>
                          <td className="px-5 py-3 text-right font-medium">
                            {row.callCount.toLocaleString()}
                          </td>
                          <td className="px-5 py-3 text-right text-sky-500 font-mono text-xs">
                            {row.inputTokens.toLocaleString()}
                          </td>
                          <td className="px-5 py-3 text-right text-amber-500 font-mono text-xs">
                            {row.outputTokens.toLocaleString()}
                          </td>
                          <td className="px-5 py-3 text-right text-emerald-500 font-mono text-xs">
                            {(row.inputTokens + row.outputTokens).toLocaleString()}
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
