export type LogLevel = 'TRACE' | 'DEBUG' | 'INFO' | 'WARN' | 'ERROR' | 'FATAL';

export interface UserResponse {
  id: string;
  email: string;
  fullName: string;
  role: string;
  createdAt: string;
}

export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface ProjectResponse {
  id: string;
  name: string;
  description: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ApiKeyResponse {
  id: string;
  name: string;
  keyPrefix: string;
  active: boolean;
  createdAt: string;
  lastUsedAt: string | null;
}

export interface ApiKeyCreatedResponse {
  id: string;
  name: string;
  keyPrefix: string;
  apiKey: string;
  createdAt: string;
}

export interface LogEntryResponse {
  eventId: string;
  projectId: string;
  level: LogLevel;
  message: string;
  service: string;
  timestamp: string;
  receivedAt: string;
  traceId?: string;
  metadata?: Record<string, unknown>;
}

export interface LogSearchResponse {
  items: LogEntryResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface TimeBucketResponse {
  timestamp: string;
  count: number;
}

export interface LogStatsResponse {
  totalCount: number;
  errorCount: number;
  errorRate: number;
  byLevel: Record<string, number>;
  byService: Record<string, number>;
  buckets: TimeBucketResponse[];
}

export type WebhookDeliveryStatus = 'SKIPPED' | 'SENT' | 'FAILED';

export interface AlertRuleResponse {
  id: string;
  projectId: string;
  name: string;
  level: LogLevel;
  service: string | null;
  keyword: string | null;
  thresholdCount: number;
  windowMinutes: number;
  cooldownMinutes: number;
  webhookUrl: string | null;
  enabled: boolean;
  lastTriggeredAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AlertEventResponse {
  id: string;
  ruleId: string;
  projectId: string;
  matchedCount: number;
  thresholdCount: number;
  windowMinutes: number;
  webhookStatus: WebhookDeliveryStatus;
  message: string;
  triggeredAt: string;
}

export interface CreateAlertRulePayload {
  name: string;
  level: LogLevel;
  service?: string;
  keyword?: string;
  thresholdCount: number;
  windowMinutes: number;
  cooldownMinutes?: number;
  webhookUrl?: string;
}

export interface ErrorResponseBody {
  timestamp?: string;
  status: number;
  error?: string;
  message: string;
  path?: string;
  validationErrors?: Record<string, string>;
}
