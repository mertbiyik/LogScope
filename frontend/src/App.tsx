import { useCallback, useEffect, useState, type FormEvent } from 'react';
import {
  Activity,
  BarChart3,
  Bell,
  FolderPlus,
  KeyRound,
  LogOut,
  ScrollText,
  Trash2,
} from 'lucide-react';
import { api, ApiError } from './api/client';
import { AlertsView } from './components/AlertsView';
import { AnalyticsView } from './components/AnalyticsView';
import { ApiKeysView } from './components/ApiKeysView';
import { AuthPage } from './components/AuthPage';
import { LogsView } from './components/LogsView';
import { AuthProvider, useAuth } from './context/AuthContext';
import type { ProjectResponse } from './types';

type Tab = 'logs' | 'analytics' | 'alerts' | 'keys';

function Dashboard() {
  const { user, logout } = useAuth();
  const [projects, setProjects] = useState<ProjectResponse[]>([]);
  const [selectedProjectId, setSelectedProjectId] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>('logs');
  const [newProjectName, setNewProjectName] = useState('');
  const [showCreateProject, setShowCreateProject] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const loadProjects = useCallback(async () => {
    try {
      const list = await api.listProjects();
      setProjects(list);
      setSelectedProjectId((prev) =>
        prev && list.some((p) => p.id === prev) ? prev : (list[0]?.id ?? null),
      );
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load projects');
    }
  }, []);

  useEffect(() => {
    loadProjects();
  }, [loadProjects]);

  const handleCreateProject = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    try {
      const created = await api.createProject(newProjectName.trim(), '');
      setNewProjectName('');
      setShowCreateProject(false);
      await loadProjects();
      setSelectedProjectId(created.id);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to create project');
    }
  };

  const handleDeleteProject = async () => {
    if (!selectedProjectId) return;
    try {
      await api.deleteProject(selectedProjectId);
      await loadProjects();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to delete project');
    }
  };

  const navItems: Array<{ id: Tab; label: string; icon: React.ReactNode }> = [
    { id: 'logs', label: 'Log Explorer', icon: <ScrollText className="h-4 w-4" /> },
    { id: 'analytics', label: 'Analytics', icon: <BarChart3 className="h-4 w-4" /> },
    { id: 'alerts', label: 'Alerts', icon: <Bell className="h-4 w-4" /> },
    { id: 'keys', label: 'API Keys', icon: <KeyRound className="h-4 w-4" /> },
  ];

  return (
    <div className="flex min-h-screen bg-slate-950 text-slate-100">
      <aside className="flex w-64 shrink-0 flex-col border-r border-slate-800 bg-slate-900/60">
        <div className="flex items-center gap-2.5 border-b border-slate-800 px-5 py-4">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg border border-emerald-500/30 bg-emerald-500/15 text-emerald-400">
            <Activity className="h-4 w-4" />
          </div>
          <div>
            <p className="text-sm font-bold text-white">LogScope</p>
            <p className="text-[11px] text-slate-500">Observability Console</p>
          </div>
        </div>

        <div className="border-b border-slate-800 p-4">
          <div className="mb-1.5 flex items-center justify-between text-[11px] uppercase tracking-wider text-slate-500">
            <span>Project</span>
            <button
              type="button"
              onClick={() => setShowCreateProject((s) => !s)}
              className="text-emerald-400 hover:text-emerald-300"
              title="Create Project"
            >
              <FolderPlus className="h-3.5 w-3.5" />
            </button>
          </div>
          {showCreateProject && (
            <form onSubmit={handleCreateProject} className="mb-2 flex gap-1.5">
              <input
                required
                value={newProjectName}
                onChange={(e) => setNewProjectName(e.target.value)}
                placeholder="Project name"
                className="w-full rounded border border-slate-700 bg-slate-950 px-2 py-1 text-xs text-white focus:border-emerald-500 focus:outline-none"
              />
              <button
                type="submit"
                className="rounded bg-emerald-600 px-2 py-1 text-xs font-medium text-white hover:bg-emerald-500"
              >
                Add
              </button>
            </form>
          )}
          <div className="flex items-center gap-1.5">
            <select
              value={selectedProjectId ?? ''}
              onChange={(e) => setSelectedProjectId(e.target.value || null)}
              className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-white focus:border-emerald-500 focus:outline-none"
            >
              {projects.length === 0 && <option value="">No projects yet</option>}
              {projects.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.name}
                </option>
              ))}
            </select>
            {selectedProjectId && (
              <button
                type="button"
                onClick={handleDeleteProject}
                title="Delete selected project"
                className="rounded-lg border border-slate-700 p-1.5 text-slate-400 hover:border-rose-700 hover:text-rose-300"
              >
                <Trash2 className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
        </div>

        <nav className="flex-1 space-y-1 p-3">
          {navItems.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => setTab(item.id)}
              className={`flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition ${
                tab === item.id
                  ? 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                  : 'text-slate-400 hover:bg-slate-800/60 hover:text-slate-200 border border-transparent'
              }`}
            >
              {item.icon}
              {item.label}
            </button>
          ))}
        </nav>

        <div className="border-t border-slate-800 p-4">
          <div className="mb-3 truncate">
            <p className="text-xs font-medium text-white truncate">{user?.fullName}</p>
            <p className="text-[11px] text-slate-500 truncate">{user?.email}</p>
          </div>
          <button
            type="button"
            onClick={logout}
            className="flex w-full items-center justify-center gap-1.5 rounded-lg border border-slate-700 bg-slate-950 py-1.5 text-xs text-slate-300 hover:bg-slate-800"
          >
            <LogOut className="h-3.5 w-3.5" />
            Sign Out
          </button>
        </div>
      </aside>

      <main className="flex-1 overflow-y-auto p-6 lg:p-8">
        {error && (
          <div className="mb-4 rounded-lg border border-rose-800/70 bg-rose-950/40 px-4 py-2 text-sm text-rose-300">
            {error}
          </div>
        )}

        {selectedProjectId ? (
          <>
            {tab === 'logs' && <LogsView projectId={selectedProjectId} />}
            {tab === 'analytics' && <AnalyticsView projectId={selectedProjectId} />}
            {tab === 'alerts' && <AlertsView projectId={selectedProjectId} />}
            {tab === 'keys' && <ApiKeysView projectId={selectedProjectId} />}
          </>
        ) : (
          <div className="flex h-[70vh] flex-col items-center justify-center rounded-2xl border border-dashed border-slate-800 bg-slate-900/30 p-8 text-center">
            <FolderPlus className="mb-3 h-10 w-10 text-emerald-400" />
            <h2 className="text-lg font-semibold text-white">Create your first project</h2>
            <p className="mt-1 max-w-sm text-sm text-slate-400">
              Projects isolate API keys, log streams, analytics, and alert rules per tenant.
            </p>
            <form onSubmit={handleCreateProject} className="mt-5 flex w-full max-w-xs gap-2">
              <input
                required
                value={newProjectName}
                onChange={(e) => setNewProjectName(e.target.value)}
                placeholder="e.g. Checkout Platform"
                className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-emerald-500 focus:outline-none"
              />
              <button
                type="submit"
                className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500"
              >
                Create
              </button>
            </form>
          </div>
        )}
      </main>
    </div>
  );
}

function AppRouter() {
  const { user, loading } = useAuth();
  if (loading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-slate-950 text-sm text-slate-400">
        Loading LogScope…
      </div>
    );
  }
  return user ? <Dashboard /> : <AuthPage />;
}

export default function App() {
  return (
    <AuthProvider>
      <AppRouter />
    </AuthProvider>
  );
}
