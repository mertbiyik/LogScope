import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Check, Copy, KeyRound, Plus, ShieldOff } from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { ApiKeyCreatedResponse, ApiKeyResponse } from '../types';

export function ApiKeysView({ projectId }: { projectId: string }) {
  const [keys, setKeys] = useState<ApiKeyResponse[]>([]);
  const [newKeyName, setNewKeyName] = useState('');
  const [createdKey, setCreatedKey] = useState<ApiKeyCreatedResponse | null>(null);
  const [copied, setCopied] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadKeys = useCallback(async () => {
    try {
      const data = await api.listApiKeys(projectId);
      setKeys(data);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load API keys');
    }
  }, [projectId]);

  useEffect(() => {
    loadKeys();
  }, [loadKeys]);

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setCopied(false);
    try {
      const res = await api.createApiKey(projectId, newKeyName.trim());
      setCreatedKey(res);
      setNewKeyName('');
      await loadKeys();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to create API key');
    }
  };

  const handleRevoke = async (keyId: string) => {
    try {
      await api.revokeApiKey(projectId, keyId);
      await loadKeys();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to revoke API key');
    }
  };

  const handleCopy = async () => {
    if (!createdKey) return;
    await navigator.clipboard.writeText(createdKey.apiKey);
    setCopied(true);
  };

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-xl font-semibold text-white">API Keys</h2>
        <p className="text-sm text-slate-400">
          Plaintext keys are displayed only once at creation and stored as SHA-256 hashes in PostgreSQL
        </p>
      </div>

      {error && (
        <div className="rounded-lg border border-rose-800/70 bg-rose-950/40 px-4 py-2 text-sm text-rose-300">
          {error}
        </div>
      )}

      <form onSubmit={handleCreate} className="flex flex-wrap gap-3">
        <input
          required
          value={newKeyName}
          onChange={(e) => setNewKeyName(e.target.value)}
          placeholder="Key name (e.g. prod-collector)"
          className="flex-1 min-w-[220px] rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white focus:border-emerald-500 focus:outline-none"
        />
        <button
          type="submit"
          className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500"
        >
          <Plus className="h-4 w-4" />
          Generate API Key
        </button>
      </form>

      {createdKey && (
        <div className="rounded-xl border border-emerald-700/60 bg-emerald-950/30 p-4">
          <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-emerald-300">
            Copy this key now — it will not be shown again
          </p>
          <div className="flex items-center gap-2">
            <code className="flex-1 overflow-x-auto rounded bg-slate-950 px-3 py-2 font-mono text-xs text-emerald-200">
              {createdKey.apiKey}
            </code>
            <button
              type="button"
              onClick={handleCopy}
              className="inline-flex items-center gap-1 rounded-lg border border-emerald-700 bg-emerald-900/50 px-3 py-2 text-xs font-medium text-emerald-200 hover:bg-emerald-800/60"
            >
              {copied ? <Check className="h-4 w-4" /> : <Copy className="h-4 w-4" />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          </div>
        </div>
      )}

      <div className="overflow-hidden rounded-xl border border-slate-800 bg-slate-900/60">
        <table className="min-w-full divide-y divide-slate-800 text-left text-sm">
          <thead className="bg-slate-900 text-xs uppercase tracking-wider text-slate-400">
            <tr>
              <th className="px-4 py-3">Name</th>
              <th className="px-4 py-3">Prefix</th>
              <th className="px-4 py-3">Status</th>
              <th className="px-4 py-3">Last Used</th>
              <th className="px-4 py-3 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800/70">
            {keys.length ? (
              keys.map((k) => (
                <tr key={k.id}>
                  <td className="px-4 py-3 font-medium text-white">
                    <span className="inline-flex items-center gap-2">
                      <KeyRound className="h-4 w-4 text-slate-500" />
                      {k.name}
                    </span>
                  </td>
                  <td className="px-4 py-3 font-mono text-xs text-slate-300">{k.keyPrefix}…</td>
                  <td className="px-4 py-3">
                    <span
                      className={`rounded border px-2 py-0.5 text-[11px] font-medium ${
                        k.active
                          ? 'border-emerald-800/60 bg-emerald-950/60 text-emerald-300'
                          : 'border-slate-700 bg-slate-800 text-slate-400'
                      }`}
                    >
                      {k.active ? 'ACTIVE' : 'REVOKED'}
                    </span>
                  </td>
                  <td className="px-4 py-3 font-mono text-xs text-slate-400">
                    {k.lastUsedAt ? new Date(k.lastUsedAt).toISOString().replace('T', ' ').slice(0, 19) : 'Never'}
                  </td>
                  <td className="px-4 py-3 text-right">
                    {k.active && (
                      <button
                        type="button"
                        onClick={() => handleRevoke(k.id)}
                        className="inline-flex items-center gap-1 rounded border border-slate-700 px-2.5 py-1 text-xs text-rose-300 hover:border-rose-700 hover:bg-rose-950/40"
                      >
                        <ShieldOff className="h-3.5 w-3.5" />
                        Revoke
                      </button>
                    )}
                  </td>
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan={5} className="px-4 py-8 text-center text-slate-500">
                  No API keys generated yet.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  );
}
