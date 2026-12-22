import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Bell, Plus, Power, RefreshCw, Trash2 } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { AlertEventResponse, AlertRuleResponse, LogLevel } from '../types';
import { LevelBadge, WebhookBadge } from './LevelBadge';

const LEVELS: LogLevel[] = ['ERROR', 'FATAL', 'WARN', 'INFO', 'DEBUG', 'TRACE'];

export function AlertsView({ projectId }: { projectId: string }) {
  const [rules, setRules] = useState<AlertRuleResponse[]>([]);
  const [events, setEvents] = useState<AlertEventResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [name, setName] = useState('');
  const [level, setLevel] = useState<LogLevel>('ERROR');
  const [service, setService] = useState('');
  const [keyword, setKeyword] = useState('');
  const [thresholdCount, setThresholdCount] = useState(3);
  const [windowMinutes, setWindowMinutes] = useState(15);
  const [cooldownMinutes, setCooldownMinutes] = useState(15);
  const [webhookUrl, setWebhookUrl] = useState('');

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [r, e] = await Promise.all([api.listAlertRules(projectId), api.listAlertEvents(projectId)]);
      setRules(r);
      setEvents(e);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load alerts');
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      await api.createAlertRule(projectId, {
        name: name.trim(),
        level,
        service: service.trim() || undefined,
        keyword: keyword.trim() || undefined,
        thresholdCount,
        windowMinutes,
        cooldownMinutes,
        webhookUrl: webhookUrl.trim() || undefined,
      });
      setName('');
      setService('');
      setKeyword('');
      setWebhookUrl('');
      await loadData();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to create alert rule');
    }
  };

  const handleToggle = async (rule: AlertRuleResponse) => {
    try {
      await api.updateAlertRuleStatus(projectId, rule.id, !rule.enabled);
      await loadData();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to update rule');
    }
  };

  const handleDelete = async (ruleId: string) => {
    try {
      await api.deleteAlertRule(projectId, ruleId);
      await loadData();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to delete rule');
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-semibold text-white">Alert Rules &amp; History</h2>
          <p className="text-sm text-slate-400">
            Threshold evaluation runs automatically with cooldown protection and optional webhooks
          </p>
        </div>
        <button
          type="button"
          onClick={loadData}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800"
        >
          <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
          Refresh
        </button>
      </div>

      {error && (
        <div className="rounded-lg border border-rose-800/70 bg-rose-950/40 px-4 py-2 text-sm text-rose-300">
          {error}
        </div>
      )}

      <form
        onSubmit={handleCreate}
        className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-900/70 p-4 md:grid-cols-6"
      >
        <input
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Rule name (e.g. Payment Spike)"
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white md:col-span-2"
        />
        <select
          value={level}
          onChange={(e) => setLevel(e.target.value as LogLevel)}
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
        >
          {LEVELS.map((l) => (
            <option key={l} value={l}>
              {l}
            </option>
          ))}
        </select>
        <input
          value={service}
          onChange={(e) => setService(e.target.value)}
          placeholder="Service (optional)"
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
        />
        <input
          value={keyword}
          onChange={(e) => setKeyword(e.target.value)}
          placeholder="Keyword (optional)"
          className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white md:col-span-2"
        />
        <label className="flex flex-col text-[11px] text-slate-400">
          Threshold Count
          <input
            type="number"
            min={1}
            value={thresholdCount}
            onChange={(e) => setThresholdCount(Number(e.target.value))}
            className="mt-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-sm text-white"
          />
        </label>
        <label className="flex flex-col text-[11px] text-slate-400">
          Window (min)
          <input
            type="number"
            min={1}
            max={1440}
            value={windowMinutes}
            onChange={(e) => setWindowMinutes(Number(e.target.value))}
            className="mt-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-sm text-white"
          />
        </label>
        <label className="flex flex-col text-[11px] text-slate-400">
          Cooldown (min)
          <input
            type="number"
            min={1}
            max={1440}
            value={cooldownMinutes}
            onChange={(e) => setCooldownMinutes(Number(e.target.value))}
            className="mt-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-sm text-white"
          />
        </label>
        <label className="flex flex-col text-[11px] text-slate-400 md:col-span-2">
          Webhook URL (optional)
          <input
            value={webhookUrl}
            onChange={(e) => setWebhookUrl(e.target.value)}
            placeholder="https://hooks.example.com/..."
            className="mt-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-1.5 text-sm text-white"
          />
        </label>
        <div className="flex items-end">
          <button
            type="submit"
            className="inline-flex w-full items-center justify-center gap-1.5 rounded-lg bg-emerald-600 px-3 py-2 text-sm font-semibold text-white hover:bg-emerald-500"
          >
            <Plus className="h-4 w-4" />
            Add Rule
          </button>
        </div>
      </form>

      <div className="rounded-xl border border-slate-800 bg-slate-900/60 overflow-hidden">
        <div className="border-b border-slate-800 px-4 py-3 text-xs font-semibold uppercase tracking-wider text-slate-400">
          Configured Rules ({rules.length})
        </div>
        <div className="divide-y divide-slate-800/70">
          {rules.length ? (
            rules.map((rule) => (
              <div key={rule.id} className="flex flex-wrap items-center justify-between gap-4 px-4 py-3">
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <Bell className={`h-4 w-4 ${rule.enabled ? 'text-emerald-400' : 'text-slate-600'}`} />
                    <span className="font-medium text-white">{rule.name}</span>
                    <LevelBadge level={rule.level} />
                    {!rule.enabled && (
                      <span className="rounded bg-slate-800 px-1.5 py-0.5 text-[10px] text-slate-400">PAUSED</span>
                    )}
                  </div>
                  <p className="text-xs text-slate-400">
                    &ge; {rule.thresholdCount} events in {rule.windowMinutes}m · cooldown {rule.cooldownMinutes}m
                    {rule.service ? ` · service: ${rule.service}` : ''}
                    {rule.keyword ? ` · keyword: "${rule.keyword}"` : ''}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => handleToggle(rule)}
                    className={`inline-flex items-center gap-1 rounded-lg border px-2.5 py-1.5 text-xs ${
                      rule.enabled
                        ? 'border-amber-700/60 bg-amber-950/40 text-amber-300 hover:bg-amber-950/70'
                        : 'border-emerald-700/60 bg-emerald-950/40 text-emerald-300 hover:bg-emerald-950/70'
                    }`}
                  >
                    <Power className="h-3.5 w-3.5" />
                    {rule.enabled ? 'Pause' : 'Enable'}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDelete(rule.id)}
                    className="rounded-lg border border-slate-700 p-1.5 text-slate-400 hover:border-rose-700 hover:text-rose-300"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                </div>
              </div>
            ))
          ) : (
            <p className="px-4 py-8 text-center text-sm text-slate-500">No alert rules created yet.</p>
          )}
        </div>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900/60 overflow-hidden">
        <div className="border-b border-slate-800 px-4 py-3 text-xs font-semibold uppercase tracking-wider text-slate-400">
          Triggered Alert Events ({events.length})
        </div>
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-800 text-left text-sm">
            <thead className="bg-slate-900 text-xs uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-4 py-3">Triggered At</th>
                <th className="px-4 py-3">Message</th>
                <th className="px-4 py-3">Matched / Threshold</th>
                <th className="px-4 py-3">Webhook</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {events.length ? (
                events.map((ev) => (
                  <tr key={ev.id}>
                    <td className="whitespace-nowrap px-4 py-2.5 font-mono text-xs text-slate-400">
                      {new Date(ev.triggeredAt).toISOString().replace('T', ' ').slice(0, 19)}
                    </td>
                    <td className="px-4 py-2.5 text-slate-200">{ev.message}</td>
                    <td className="whitespace-nowrap px-4 py-2.5 font-mono text-xs text-rose-300">
                      {ev.matchedCount} / {ev.thresholdCount}
                    </td>
                    <td className="whitespace-nowrap px-4 py-2.5">
                      <WebhookBadge status={ev.webhookStatus} />
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan={4} className="px-4 py-8 text-center text-slate-500">
                    No alerts have triggered yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
