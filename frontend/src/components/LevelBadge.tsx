import type { LogLevel, WebhookDeliveryStatus } from '../types';

const LEVEL_STYLES: Record<LogLevel, string> = {
  TRACE: 'bg-slate-800 text-slate-300 border-slate-700',
  DEBUG: 'bg-cyan-950/60 text-cyan-300 border-cyan-800/60',
  INFO: 'bg-emerald-950/60 text-emerald-300 border-emerald-800/60',
  WARN: 'bg-amber-950/60 text-amber-300 border-amber-800/60',
  ERROR: 'bg-rose-950/60 text-rose-300 border-rose-800/60',
  FATAL: 'bg-purple-950/70 text-purple-300 border-purple-700/70',
};

export function LevelBadge({ level }: { level: LogLevel }) {
  return (
    <span
      className={`inline-flex items-center rounded border px-2 py-0.5 text-[11px] font-semibold tracking-wide ${LEVEL_STYLES[level]}`}
    >
      {level}
    </span>
  );
}

const WEBHOOK_STYLES: Record<WebhookDeliveryStatus, string> = {
  SENT: 'bg-emerald-950/60 text-emerald-300 border-emerald-800/60',
  FAILED: 'bg-rose-950/60 text-rose-300 border-rose-800/60',
  SKIPPED: 'bg-slate-800 text-slate-300 border-slate-700',
};

export function WebhookBadge({ status }: { status: WebhookDeliveryStatus }) {
  return (
    <span
      className={`inline-flex items-center rounded border px-2 py-0.5 text-[11px] font-medium ${WEBHOOK_STYLES[status]}`}
    >
      {status}
    </span>
  );
}
