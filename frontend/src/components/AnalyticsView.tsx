import { useCallback, useEffect, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { AlertTriangle, Layers, RefreshCw, Server, Terminal } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { LogStatsResponse } from '../types';

const INTERVALS = ['1m', '5m', '15m', '30m', '1h', '6h', '12h', '1d'];

const LEVEL_COLORS: Record<string, string> = {
  TRACE: '#94a3b8',
  DEBUG: '#22d3ee',
  INFO: '#10b981',
  WARN: '#f59e0b',
  ERROR: '#f43f5e',
  FATAL: '#a855f7',
};

export function AnalyticsView({ projectId }: { projectId: string }) {
  const [interval, setInterval] = useState('1h');
  const [stats, setStats] = useState<LogStatsResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadStats = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.getStats(projectId, { interval });
      setStats(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load analytics');
    } finally {
      setLoading(false);
    }
  }, [projectId, interval]);

  useEffect(() => {
    loadStats();
  }, [loadStats]);

  const bucketData = (stats?.buckets ?? []).map((b) => ({
    label: new Date(b.timestamp).toISOString().slice(11, 16),
    count: b.count,
  }));

  const levelData = Object.entries(stats?.byLevel ?? {}).map(([name, value]) => ({
    name,
    value,
  }));

  const serviceData = Object.entries(stats?.byService ?? {})
    .sort((a, b) => b[1] - a[1])
    .map(([name, value]) => ({ name, value }));

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-semibold text-white">Analytics &amp; Aggregations</h2>
          <p className="text-sm text-slate-400">Real-time Elasticsearch aggregations scoped to this project</p>
        </div>
        <div className="flex items-center gap-2">
          <select
            value={interval}
            onChange={(e) => setInterval(e.target.value)}
            className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-white"
          >
            {INTERVALS.map((iv) => (
              <option key={iv} value={iv}>
                Interval: {iv}
              </option>
            ))}
          </select>
          <button
            type="button"
            onClick={loadStats}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>
      </div>

      {error && (
        <div className="rounded-lg border border-rose-800/70 bg-rose-950/40 px-4 py-2 text-sm text-rose-300">
          {error}
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <KpiCard
          title="Total Logs"
          value={stats ? stats.totalCount.toLocaleString() : '—'}
          icon={<Terminal className="h-4 w-4 text-emerald-400" />}
        />
        <KpiCard
          title="Errors (ERROR + FATAL)"
          value={stats ? stats.errorCount.toLocaleString() : '—'}
          icon={<AlertTriangle className="h-4 w-4 text-rose-400" />}
        />
        <KpiCard
          title="Error Rate"
          value={stats ? `${(stats.errorRate * 100).toFixed(1)}%` : '—'}
          icon={<Layers className="h-4 w-4 text-amber-400" />}
        />
        <KpiCard
          title="Active Services"
          value={stats ? String(serviceData.length) : '—'}
          icon={<Server className="h-4 w-4 text-sky-400" />}
        />
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
        <h3 className="mb-4 text-sm font-semibold text-slate-200">Log Volume Over Time ({interval})</h3>
        {bucketData.length > 0 ? (
          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={bucketData}>
                <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                <XAxis dataKey="label" stroke="#94a3b8" fontSize={12} />
                <YAxis stroke="#94a3b8" fontSize={12} allowDecimals={false} />
                <Tooltip
                  contentStyle={{ backgroundColor: '#0f172a', borderColor: '#334155', color: '#f8fafc' }}
                />
                <Bar dataKey="count" fill="#10b981" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        ) : (
          <p className="py-16 text-center text-sm text-slate-500">No time-series buckets yet.</p>
        )}
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <h3 className="mb-4 text-sm font-semibold text-slate-200">Distribution by Level</h3>
          {levelData.length > 0 ? (
            <div className="h-56 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={levelData}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#1e293b" />
                  <XAxis dataKey="name" stroke="#94a3b8" fontSize={12} />
                  <YAxis stroke="#94a3b8" fontSize={12} allowDecimals={false} />
                  <Tooltip
                    contentStyle={{ backgroundColor: '#0f172a', borderColor: '#334155', color: '#f8fafc' }}
                  />
                  <Bar dataKey="value" radius={[4, 4, 0, 0]}>
                    {levelData.map((entry) => (
                      <Cell key={entry.name} fill={LEVEL_COLORS[entry.name] ?? '#64748b'} />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          ) : (
            <p className="py-12 text-center text-sm text-slate-500">No data available.</p>
          )}
        </div>

        <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <h3 className="mb-4 text-sm font-semibold text-slate-200">Top Services</h3>
          {serviceData.length > 0 ? (
            <div className="space-y-3">
              {serviceData.map((item) => {
                const pct = stats && stats.totalCount > 0 ? (item.value / stats.totalCount) * 100 : 0;
                return (
                  <div key={item.name} className="space-y-1">
                    <div className="flex justify-between text-xs">
                      <span className="font-mono text-sky-300">{item.name}</span>
                      <span className="text-slate-400">
                        {item.value} ({pct.toFixed(1)}%)
                      </span>
                    </div>
                    <div className="h-2 overflow-hidden rounded-full bg-slate-800">
                      <div className="h-full rounded-full bg-sky-500" style={{ width: `${pct}%` }} />
                    </div>
                  </div>
                );
              })}
            </div>
          ) : (
            <p className="py-12 text-center text-sm text-slate-500">No services recorded yet.</p>
          )}
        </div>
      </div>
    </div>
  );
}

function KpiCard({ title, value, icon }: { title: string; value: string; icon: React.ReactNode }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
      <div className="flex items-center justify-between text-xs text-slate-400">
        <span>{title}</span>
        {icon}
      </div>
      <p className="mt-2 text-2xl font-bold tracking-tight text-white">{value}</p>
    </div>
  );
}
