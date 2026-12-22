import { useCallback, useEffect, useState, type FormEvent } from 'react';
import {
  ArrowDownUp,
  ChevronLeft,
  ChevronRight,
  RefreshCw,
  Search,
  Send,
  X,
} from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { LogEntryResponse, LogLevel, LogSearchResponse } from '../types';
import { LevelBadge } from './LevelBadge';

const LEVELS: Array<'' | LogLevel> = ['', 'TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR', 'FATAL'];

export function LogsView({ projectId }: { projectId: string }) {
  const [queryText, setQueryText] = useState('');
  const [level, setLevel] = useState<'' | LogLevel>('');
  const [service, setService] = useState('');
  const [sortDir, setSortDir] = useState<'desc' | 'asc'>('desc');
  const [page, setPage] = useState(0);
  const [result, setResult] = useState<LogSearchResponse | null>(null);
  const [selectedLog, setSelectedLog] = useState<LogEntryResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [showSendModal, setShowSendModal] = useState(false);
  const [testApiKey, setTestApiKey] = useState('');
  const [testLevel, setTestLevel] = useState<LogLevel>('ERROR');
  const [testService, setTestService] = useState('payment-service');
  const [testMessage, setTestMessage] = useState('Gateway timeout while charging order');
  const [sendFeedback, setSendFeedback] = useState<string | null>(null);

  const fetchLogs = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await api.searchLogs(projectId, {
        q: queryText || undefined,
        level: level || undefined,
        service: service || undefined,
        page,
        size: 15,
        sortDir,
      });
      setResult(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load logs');
    } finally {
      setLoading(false);
    }
  }, [projectId, queryText, level, service, page, sortDir]);

  useEffect(() => {
    fetchLogs();
  }, [fetchLogs]);

  const handleSearch = (e: FormEvent) => {
    e.preventDefault();
    setPage(0);
    fetchLogs();
  };

  const handleSendTestLog = async (e: FormEvent) => {
    e.preventDefault();
    setSendFeedback(null);
    try {
      const res = await api.ingestTestLog(testApiKey.trim(), {
        level: testLevel,
        service: testService.trim(),
        message: testMessage.trim(),
        traceId: `ui-${Date.now()}`,
        metadata: { source: 'dashboard-ui' },
      });
      setSendFeedback(`Accepted (${res.eventId}). Refreshing in 2s...`);
      setTimeout(() => {
        fetchLogs();
      }, 2000);
    } catch (err) {
      setSendFeedback(err instanceof ApiError ? `Error: ${err.message}` : 'Failed to send log');
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-xl font-semibold text-white">Log Explorer</h2>
          <p className="text-sm text-slate-400">Full-text Elasticsearch search across your project stream</p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setShowSendModal(true)}
            className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-emerald-500"
          >
            <Send className="h-4 w-4" />
            Send Test Log
          </button>
          <button
            type="button"
            onClick={fetchLogs}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-sm text-slate-200 hover:bg-slate-800"
          >
            <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>
      </div>

      <form
        onSubmit={handleSearch}
        className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-900/70 p-4 md:grid-cols-12"
      >
        <div className="relative md:col-span-5">
          <Search className="absolute left-3 top-2.5 h-4 w-4 text-slate-500" />
          <input
            type="text"
            value={queryText}
            onChange={(e) => setQueryText(e.target.value)}
            placeholder="Search message text (e.g. timeout, database)..."
            className="w-full rounded-lg border border-slate-700 bg-slate-950 py-2 pl-9 pr-3 text-sm text-white placeholder-slate-500 focus:border-emerald-500 focus:outline-none"
          />
        </div>
        <div className="md:col-span-2">
          <select
            value={level}
            onChange={(e) => {
              setLevel(e.target.value as '' | LogLevel);
              setPage(0);
            }}
            className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-emerald-500 focus:outline-none"
          >
            {LEVELS.map((lvl) => (
              <option key={lvl || 'ALL'} value={lvl}>
                {lvl || 'All Levels'}
              </option>
            ))}
          </select>
        </div>
        <div className="md:col-span-3">
          <input
            type="text"
            value={service}
            onChange={(e) => setService(e.target.value)}
            placeholder="Filter by service..."
            className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white placeholder-slate-500 focus:border-emerald-500 focus:outline-none"
          />
        </div>
        <div className="flex gap-2 md:col-span-2">
          <button
            type="button"
            onClick={() => setSortDir((d) => (d === 'desc' ? 'asc' : 'desc'))}
            title="Toggle timestamp sort direction"
            className="inline-flex items-center justify-center rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-300 hover:bg-slate-800"
          >
            <ArrowDownUp className="h-4 w-4" />
          </button>
          <button
            type="submit"
            className="flex-1 rounded-lg bg-slate-100 px-3 py-2 text-sm font-semibold text-slate-950 hover:bg-white"
          >
            Search
          </button>
        </div>
      </form>

      {error && (
        <div className="rounded-lg border border-rose-800/70 bg-rose-950/40 px-4 py-2 text-sm text-rose-300">
          {error}
        </div>
      )}

      <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/60">
        <div className="overflow-x-auto">
          <table className="min-w-full divide-y divide-slate-800 text-left text-sm">
            <thead className="bg-slate-900 text-xs uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-4 py-3">Timestamp (UTC)</th>
                <th className="px-4 py-3">Level</th>
                <th className="px-4 py-3">Service</th>
                <th className="px-4 py-3">Message</th>
                <th className="px-4 py-3">Trace ID</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {result?.items.length ? (
                result.items.map((log) => (
                  <tr
                    key={log.eventId}
                    onClick={() => setSelectedLog(log)}
                    className="cursor-pointer transition hover:bg-slate-800/50"
                  >
                    <td className="whitespace-nowrap px-4 py-2.5 font-mono text-xs text-slate-400">
                      {new Date(log.timestamp).toISOString().replace('T', ' ').slice(0, 19)}
                    </td>
                    <td className="whitespace-nowrap px-4 py-2.5">
                      <LevelBadge level={log.level} />
                    </td>
                    <td className="whitespace-nowrap px-4 py-2.5 font-mono text-xs text-sky-300">
                      {log.service}
                    </td>
                    <td className="max-w-xl truncate px-4 py-2.5 text-slate-200">{log.message}</td>
                    <td className="whitespace-nowrap px-4 py-2.5 font-mono text-xs text-slate-500">
                      {log.traceId ?? '—'}
                    </td>
                  </tr>
                ))
              ) : (
                <tr>
                  <td colSpan={5} className="px-4 py-12 text-center text-slate-500">
                    {loading ? 'Loading logs...' : 'No logs match the current filters.'}
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>

        <div className="flex items-center justify-between border-t border-slate-800 bg-slate-900 px-4 py-3 text-xs text-slate-400">
          <span>
            {result ? `${result.totalElements} total logs · Page ${result.page + 1} of ${Math.max(1, result.totalPages)}` : '—'}
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              disabled={!result || page <= 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="inline-flex items-center gap-1 rounded border border-slate-700 px-2.5 py-1 hover:bg-slate-800 disabled:opacity-40"
            >
              <ChevronLeft className="h-3.5 w-3.5" />
              Prev
            </button>
            <button
              type="button"
              disabled={!result || page + 1 >= result.totalPages}
              onClick={() => setPage((p) => p + 1)}
              className="inline-flex items-center gap-1 rounded border border-slate-700 px-2.5 py-1 hover:bg-slate-800 disabled:opacity-40"
            >
              Next
              <ChevronRight className="h-3.5 w-3.5" />
            </button>
          </div>
        </div>
      </div>

      {selectedLog && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/60 backdrop-blur-sm">
          <div className="h-full w-full max-w-lg overflow-y-auto border-l border-slate-800 bg-slate-900 p-6 shadow-2xl">
            <div className="mb-5 flex items-center justify-between">
              <div className="flex items-center gap-2">
                <LevelBadge level={selectedLog.level} />
                <span className="font-mono text-sm text-sky-300">{selectedLog.service}</span>
              </div>
              <button
                type="button"
                onClick={() => setSelectedLog(null)}
                className="rounded-lg p-1 text-slate-400 hover:bg-slate-800 hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <div className="space-y-4 text-sm">
              <div>
                <p className="text-xs uppercase text-slate-500">Message</p>
                <p className="mt-1 rounded-lg border border-slate-800 bg-slate-950 p-3 text-slate-100">
                  {selectedLog.message}
                </p>
              </div>
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div className="rounded-lg border border-slate-800 bg-slate-950 p-3">
                  <p className="text-slate-500">Event ID</p>
                  <p className="mt-1 break-all font-mono text-slate-200">{selectedLog.eventId}</p>
                </div>
                <div className="rounded-lg border border-slate-800 bg-slate-950 p-3">
                  <p className="text-slate-500">Trace ID</p>
                  <p className="mt-1 break-all font-mono text-slate-200">{selectedLog.traceId ?? '—'}</p>
                </div>
                <div className="rounded-lg border border-slate-800 bg-slate-950 p-3">
                  <p className="text-slate-500">Timestamp</p>
                  <p className="mt-1 font-mono text-slate-200">{selectedLog.timestamp}</p>
                </div>
                <div className="rounded-lg border border-slate-800 bg-slate-950 p-3">
                  <p className="text-slate-500">Received At</p>
                  <p className="mt-1 font-mono text-slate-200">{selectedLog.receivedAt}</p>
                </div>
              </div>
              {selectedLog.metadata && (
                <div>
                  <p className="text-xs uppercase text-slate-500">Metadata</p>
                  <pre className="mt-1 overflow-x-auto rounded-lg border border-slate-800 bg-slate-950 p-3 font-mono text-xs text-emerald-300">
                    {JSON.stringify(selectedLog.metadata, null, 2)}
                  </pre>
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {showSendModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <div className="w-full max-w-md rounded-2xl border border-slate-800 bg-slate-900 p-6 shadow-2xl">
            <div className="mb-4 flex items-center justify-between">
              <h3 className="text-lg font-semibold text-white">Send Test Log</h3>
              <button
                type="button"
                onClick={() => {
                  setShowSendModal(false);
                  setSendFeedback(null);
                }}
                className="rounded p-1 text-slate-400 hover:bg-slate-800"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <form onSubmit={handleSendTestLog} className="space-y-3">
              <div>
                <label className="mb-1 block text-xs text-slate-400">Project API Key (ls_...)</label>
                <input
                  required
                  value={testApiKey}
                  onChange={(e) => setTestApiKey(e.target.value)}
                  placeholder="ls_..."
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 font-mono text-xs text-white focus:border-emerald-500 focus:outline-none"
                />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="mb-1 block text-xs text-slate-400">Level</label>
                  <select
                    value={testLevel}
                    onChange={(e) => setTestLevel(e.target.value as LogLevel)}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
                  >
                    {LEVELS.filter(Boolean).map((l) => (
                      <option key={l} value={l}>
                        {l}
                      </option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="mb-1 block text-xs text-slate-400">Service</label>
                  <input
                    required
                    value={testService}
                    onChange={(e) => setTestService(e.target.value)}
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
                  />
                </div>
              </div>
              <div>
                <label className="mb-1 block text-xs text-slate-400">Message</label>
                <textarea
                  required
                  rows={3}
                  value={testMessage}
                  onChange={(e) => setTestMessage(e.target.value)}
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white"
                />
              </div>
              {sendFeedback && (
                <p className="rounded bg-slate-950 px-3 py-2 text-xs text-emerald-300">{sendFeedback}</p>
              )}
              <button
                type="submit"
                className="w-full rounded-lg bg-emerald-600 py-2 text-sm font-semibold text-white hover:bg-emerald-500"
              >
                Ingest Event (202)
              </button>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
