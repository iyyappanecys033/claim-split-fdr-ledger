import React from 'react';
import type { AuthenticatedPrincipal, InstrumentSummary } from '../types';

interface Props {
  principal: AuthenticatedPrincipal;
  instruments: InstrumentSummary[];
}

export const RoleDashboardBanner: React.FC<Props> = ({ principal, instruments }) => {
  const roles = principal.roles;
  const isInstitution = roles.includes('INSTITUTION_USER') || roles.includes('INSTITUTION_ADMIN');
  const isRegulator = roles.includes('REGULATOR_REVIEWER') || roles.includes('REGULATOR_APPROVER');
  const isBank = roles.includes('BANK_VERIFIER');
  const isAuditor = roles.includes('AUDITOR');
  const isAdmin = roles.includes('SUPER_ADMIN') || roles.includes('SECURITY_ADMIN');

  const total = instruments.length;
  const unattested = instruments.filter((i) => i.lifecycleState === 'UNATTESTED').length;
  const active = instruments.filter((i) =>
    ['ACTIVE', 'EXPIRING_SOON', 'MATURED', 'RENEWED'].includes(i.lifecycleState),
  ).length;
  const releaseRequested = instruments.filter((i) => i.lifecycleState === 'RELEASE_REQUESTED').length;
  const released = instruments.filter((i) => i.lifecycleState === 'RELEASED').length;

  let title = 'Compliance & Audit Dashboard';
  let subtitle = 'Read-only instrument inspection and cryptographic SHA-256 ledger verification.';
  let accent = 'border-slate-700 bg-slate-900/80';

  if (isInstitution) {
    title = 'Institution Treasury Dashboard';
    subtitle =
      'Register FDR instruments, upload PDF scans or submit versioned claims, and initiate release requests.';
    accent = 'border-sky-800/70 bg-sky-950/30';
  } else if (isRegulator) {
    title = roles.includes('REGULATOR_APPROVER')
      ? 'Regulator Approver Dashboard'
      : 'Regulator Reviewer Dashboard';
    subtitle = roles.includes('REGULATOR_APPROVER')
      ? 'Perform final release approval/rejection once independent review, bank evidence, and zero discrepancies pass.'
      : 'Conduct independent regulatory review of release requests and verify claim-vs-attestation discrepancies.';
    accent = 'border-purple-800/70 bg-purple-950/30';
  } else if (isBank) {
    title = 'Bank Verifier Dashboard';
    subtitle =
      'Submit and manage independent bank release evidence for instruments in RELEASE_REQUESTED state.';
    accent = 'border-teal-800/70 bg-teal-950/30';
  } else if (isAdmin) {
    title = 'Platform & Security Administration Dashboard';
    subtitle =
      'Manage AES-256-GCM bank verifier HMAC keys, user invitations, and platform security configuration.';
    accent = 'border-amber-800/70 bg-amber-950/30';
  } else if (isAuditor) {
    title = 'Independent Auditor Dashboard';
    subtitle =
      'Inspect instruments, claim histories, discrepancies, and verify the SHA-256 decision ledger chain.';
    accent = 'border-emerald-800/70 bg-emerald-950/30';
  }

  return (
    <section className={`max-w-7xl mx-auto mb-5 rounded-xl border p-4 ${accent}`}>
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-base font-bold text-white">{title}</h2>
          <p className="text-xs text-slate-300 mt-0.5">{subtitle}</p>
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-2.5 text-center">
          <StatCard label="Total" value={total} color="text-white" />
          <StatCard label="Unattested" value={unattested} color="text-slate-300" />
          <StatCard label="Active / Matured" value={active} color="text-emerald-300" />
          <StatCard label="Release Pending" value={releaseRequested} color="text-purple-300" />
          <StatCard label="Released" value={released} color="text-teal-300" />
        </div>
      </div>
    </section>
  );
};

function StatCard({ label, value, color }: { label: string; value: number; color: string }) {
  return (
    <div className="rounded-lg border border-slate-800 bg-slate-950/70 px-3 py-1.5 min-w-20">
      <div className={`text-base font-bold font-mono ${color}`}>{value}</div>
      <div className="text-[10px] uppercase tracking-wider text-slate-400">{label}</div>
    </div>
  );
}
