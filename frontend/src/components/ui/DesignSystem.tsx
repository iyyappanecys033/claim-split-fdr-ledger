import React from 'react';
import { AlertTriangleIcon, ShieldCheckIcon } from './Icons';

export type BadgeTone = 'neutral' | 'success' | 'warning' | 'danger' | 'info' | 'purple';

const TONE_MAP: Record<BadgeTone, string> = {
  neutral: 'bg-slate-100 text-slate-700 border-slate-200',
  success: 'bg-emerald-50 text-[#15803D] border-emerald-200',
  warning: 'bg-amber-50 text-[#D97706] border-amber-200',
  danger: 'bg-red-50 text-[#DC2626] border-red-200',
  info: 'bg-sky-50 text-[#0369A1] border-sky-200',
  purple: 'bg-indigo-50 text-indigo-700 border-indigo-200',
};

export function lifecycleTone(state: string): BadgeTone {
  switch (state) {
    case 'ACTIVE':
    case 'RELEASED':
      return 'success';
    case 'EXPIRING_SOON':
      return 'warning';
    case 'MATURED':
    case 'RENEWED':
      return 'info';
    case 'RELEASE_REQUESTED':
      return 'purple';
    default:
      return 'neutral';
  }
}

export const StatusBadge: React.FC<{ label: string; tone?: BadgeTone }> = ({
  label,
  tone = 'neutral',
}) => (
  <span
    className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[11px] font-semibold tracking-wide ${TONE_MAP[tone]}`}
  >
    {label}
  </span>
);

export const StatCard: React.FC<{
  label: string;
  value: string | number;
  helper?: string;
  tone?: 'default' | 'success' | 'warning' | 'danger' | 'info';
}> = ({ label, value, helper, tone = 'default' }) => {
  const accent =
    tone === 'success'
      ? 'text-[#15803D]'
      : tone === 'warning'
        ? 'text-[#D97706]'
        : tone === 'danger'
          ? 'text-[#DC2626]'
          : tone === 'info'
            ? 'text-[#0369A1]'
            : 'text-[#172033]';

  return (
    <div className="rounded-xl border border-[#E2E8F0] bg-white p-4 shadow-xs">
      <div className="text-xs font-medium text-[#64748B]">{label}</div>
      <div className={`mt-1 text-2xl font-bold tabular-nums ${accent}`}>{value}</div>
      {helper && <div className="mt-1 text-[11px] text-[#64748B]">{helper}</div>}
    </div>
  );
};

export const PageHeader: React.FC<{
  title: string;
  subtitle?: string;
  actions?: React.ReactNode;
}> = ({ title, subtitle, actions }) => (
  <div className="mb-5 flex flex-wrap items-start justify-between gap-4 border-b border-[#E2E8F0] pb-4">
    <div>
      <h1 className="text-xl font-bold tracking-tight text-[#14243A]">{title}</h1>
      {subtitle && <p className="mt-1 text-sm text-[#64748B]">{subtitle}</p>}
    </div>
    {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
  </div>
);

export const EmptyState: React.FC<{
  title: string;
  description: string;
  action?: React.ReactNode;
}> = ({ title, description, action }) => (
  <div className="rounded-xl border border-dashed border-[#CBD5E1] bg-white p-8 text-center">
    <div className="mx-auto mb-3 flex h-10 w-10 items-center justify-center rounded-full bg-slate-100 text-[#64748B]">
      <ShieldCheckIcon className="w-5 h-5" />
    </div>
    <h3 className="text-sm font-semibold text-[#172033]">{title}</h3>
    <p className="mx-auto mt-1 max-w-md text-xs text-[#64748B]">{description}</p>
    {action && <div className="mt-4">{action}</div>}
  </div>
);

export const LoadingSkeleton: React.FC<{ rows?: number }> = ({ rows = 4 }) => (
  <div className="space-y-3 rounded-xl border border-[#E2E8F0] bg-white p-5" aria-busy="true">
    <div className="h-4 w-1/3 animate-pulse rounded bg-slate-200" />
    {Array.from({ length: rows }).map((_, i) => (
      <div key={i} className="h-10 w-full animate-pulse rounded bg-slate-100" />
    ))}
  </div>
);

export const ErrorState: React.FC<{ message: string; onRetry?: () => void }> = ({
  message,
  onRetry,
}) => (
  <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-[#DC2626] flex items-center justify-between gap-3">
    <div className="flex items-center gap-2">
      <AlertTriangleIcon className="w-5 h-5 shrink-0" />
      <span>{message}</span>
    </div>
    {onRetry && (
      <button
        type="button"
        onClick={onRetry}
        className="rounded-lg border border-red-300 bg-white px-3 py-1.5 text-xs font-semibold text-[#DC2626] hover:bg-red-100"
      >
        Retry
      </button>
    )}
  </div>
);

export const PermissionDenied: React.FC<{ message?: string }> = ({
  message = 'Your current role does not have server-side permission to access this workspace.',
}) => (
  <div className="rounded-xl border border-amber-200 bg-amber-50 p-6 text-center">
    <h3 className="text-sm font-bold text-[#14243A]">Access Restricted</h3>
    <p className="mt-1 text-xs text-[#64748B]">{message}</p>
  </div>
);

export const AlertBanner: React.FC<{
  tone: 'info' | 'warning' | 'danger' | 'success';
  title: string;
  detail?: string;
}> = ({ tone, title, detail }) => {
  const styles =
    tone === 'danger'
      ? 'border-red-200 bg-red-50 text-[#DC2626]'
      : tone === 'warning'
        ? 'border-amber-200 bg-amber-50 text-[#92400E]'
        : tone === 'success'
          ? 'border-emerald-200 bg-emerald-50 text-[#15803D]'
          : 'border-sky-200 bg-sky-50 text-[#0369A1]';
  return (
    <div className={`rounded-xl border px-4 py-3 text-xs ${styles}`} role="status">
      <div className="font-semibold">{title}</div>
      {detail && <div className="mt-0.5 opacity-90">{detail}</div>}
    </div>
  );
};

export const ConfirmationDialog: React.FC<{
  open: boolean;
  title: string;
  description: string;
  confirmLabel: string;
  danger?: boolean;
  busy?: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}> = ({ open, title, description, confirmLabel, danger, busy, onCancel, onConfirm }) => {
  if (!open) return null;
  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-[#0B1728]/60 p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="confirm-dialog-title"
    >
      <div className="w-full max-w-md rounded-2xl border border-[#E2E8F0] bg-white p-6 shadow-xl">
        <h2 id="confirm-dialog-title" className="text-base font-bold text-[#14243A]">
          {title}
        </h2>
        <p className="mt-2 text-xs leading-relaxed text-[#64748B]">{description}</p>
        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            disabled={busy}
            onClick={onCancel}
            className="rounded-lg border border-[#E2E8F0] bg-white px-3.5 py-2 text-xs font-semibold text-[#172033] hover:bg-slate-50"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={busy}
            onClick={onConfirm}
            className={`rounded-lg px-4 py-2 text-xs font-semibold text-white disabled:opacity-50 ${
              danger ? 'bg-[#DC2626] hover:bg-red-700' : 'bg-[#2563EB] hover:bg-blue-700'
            }`}
          >
            {busy ? 'Processing...' : confirmLabel}
          </button>
        </div>
      </div>
    </div>
  );
};

export function formatPaiseAsInr(paise: number | null | undefined): string {
  if (paise == null || Number.isNaN(paise)) return '—';
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: 2,
  }).format(paise / 100);
}
