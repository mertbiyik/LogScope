import type {
  AlertEventResponse,
  AlertRuleResponse,
  ApiKeyCreatedResponse,
  ApiKeyResponse,
  CreateAlertRulePayload,
  ErrorResponseBody,
  LogLevel,
  LogSearchResponse,
  LogStatsResponse,
  ProjectResponse,
  TokenResponse,
  UserResponse,
} from '../types';

export class ApiError extends Error {
  status: number;
  validationErrors?: Record<string, string>;

  constructor(status: number, message: string, validationErrors?: Record<string, string>) {
    super(message);
    this.status = status;
    this.validationErrors = validationErrors;
  }
}

const TOKEN_STORAGE_KEY = 'logscope_jwt_token';

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY);
}

export function setStoredToken(token: string | null): void {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY);
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const token = getStoredToken();
  const headers = new Headers(options.headers);
  if (options.body && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (token && !headers.has('X-API-Key') && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const response = await fetch(path, { ...options, headers });
  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  const data = text ? JSON.parse(text) : null;

  if (!response.ok) {
    const err = data as ErrorResponseBody | null;
    throw new ApiError(
      response.status,
      err?.message ?? `Request failed with status ${response.status}`,
      err?.validationErrors,
    );
  }

  return data as T;
}

export const api = {
  register(email: string, password: string, fullName: string) {
    return request<UserResponse>('/api/v1/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName }),
    });
  },
  login(email: string, password: string) {
    return request<TokenResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
  },
  me() {
    return request<UserResponse>('/api/v1/auth/me');
  },
  listProjects() {
    return request<ProjectResponse[]>('/api/v1/projects');
  },
  createProject(name: string, description: string) {
    return request<ProjectResponse>('/api/v1/projects', {
      method: 'POST',
      body: JSON.stringify({ name, description: description || null }),
    });
  },
  deleteProject(projectId: string) {
    return request<void>(`/api/v1/projects/${projectId}`, { method: 'DELETE' });
  },
  listApiKeys(projectId: string) {
    return request<ApiKeyResponse[]>(`/api/v1/projects/${projectId}/api-keys`);
  },
  createApiKey(projectId: string, name: string) {
    return request<ApiKeyCreatedResponse>(`/api/v1/projects/${projectId}/api-keys`, {
      method: 'POST',
      body: JSON.stringify({ name }),
    });
  },
  revokeApiKey(projectId: string, keyId: string) {
    return request<void>(`/api/v1/projects/${projectId}/api-keys/${keyId}`, {
      method: 'DELETE',
    });
  },
  searchLogs(
    projectId: string,
    params: {
      q?: string;
      level?: string;
      service?: string;
      from?: string;
      to?: string;
      page?: number;
      size?: number;
      sortDir?: 'asc' | 'desc';
    },
  ) {
    const query = new URLSearchParams();
    if (params.q) query.set('q', params.q);
    if (params.level) query.set('level', params.level);
    if (params.service) query.set('service', params.service);
    if (params.from) query.set('from', params.from);
    if (params.to) query.set('to', params.to);
    query.set('page', String(params.page ?? 0));
    query.set('size', String(params.size ?? 20));
    query.set('sortDir', params.sortDir ?? 'desc');
    return request<LogSearchResponse>(`/api/v1/projects/${projectId}/logs?${query.toString()}`);
  },
  getStats(projectId: string, params: { from?: string; to?: string; interval?: string }) {
    const query = new URLSearchParams();
    if (params.from) query.set('from', params.from);
    if (params.to) query.set('to', params.to);
    query.set('interval', params.interval ?? '1h');
    return request<LogStatsResponse>(`/api/v1/projects/${projectId}/logs/stats?${query.toString()}`);
  },
  listAlertRules(projectId: string) {
    return request<AlertRuleResponse[]>(`/api/v1/projects/${projectId}/alerts/rules`);
  },
  createAlertRule(projectId: string, payload: CreateAlertRulePayload) {
    return request<AlertRuleResponse>(`/api/v1/projects/${projectId}/alerts/rules`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },
  updateAlertRuleStatus(projectId: string, ruleId: string, enabled: boolean) {
    return request<AlertRuleResponse>(`/api/v1/projects/${projectId}/alerts/rules/${ruleId}`, {
      method: 'PATCH',
      body: JSON.stringify({ enabled }),
    });
  },
  deleteAlertRule(projectId: string, ruleId: string) {
    return request<void>(`/api/v1/projects/${projectId}/alerts/rules/${ruleId}`, {
      method: 'DELETE',
    });
  },
  listAlertEvents(projectId: string) {
    return request<AlertEventResponse[]>(`/api/v1/projects/${projectId}/alerts/events`);
  },
  ingestTestLog(
    apiKey: string,
    payload: { level: LogLevel; service: string; message: string; traceId?: string; metadata?: Record<string, unknown> },
  ) {
    return request<{ accepted: number; eventId: string }>('/api/v1/logs', {
      method: 'POST',
      headers: { 'X-API-Key': apiKey },
      body: JSON.stringify(payload),
    });
  },
};
