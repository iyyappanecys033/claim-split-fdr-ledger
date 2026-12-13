import React from 'react';
import type { AppRoute } from '../router';
import type { AuthenticatedPrincipal, InstrumentSummary, LedgerVerifyResult } from '../types';
import {
  AlertBanner,
  EmptyState,
  PageHeader,
  StatCard,
  StatusBadge,
  lifecycleTone,
} from '../components/ui/DesignSystem';

interface Props {
  principal: AuthenticatedPrincipal;
  instruments: InstrumentSummary[];
  ledgerVerify: LedgerVerifyResult | null;
  onNavigate: (route: AppRoute) => void;
}

export const RoleDashboardPage: React.FC<Props> = ({
  principal,
  instruments,
  ledgerVerify,
  onNavigate,
}) => {
  const roles = principal.roles;
  const isInstitution = roles.includes('INSTITUTION_USER') || roles.includes('INSTITUTION_ADMIN');
  const isReviewer = roles.includes('REGULATOR_REVIEWER');
  const isApprover = roles.includes('REGULATOR_APPROVER');
  const isBank = roles.includes('BANK_VERIFIER');
  const isAuditor = roles.includes('AUDITOR');
  const isAdmin = roles.includes('SUPER_ADMIN') || roles.includes('SECURITY_ADMIN');

  const unattested = instruments.filter((i) => i.lifecycleState === 'UNATTESTED');
  const active = instruments.filter((i) =>
    ['ACTIVE', 'EXPIRING_SOON', 'MATURED', 'RENEWED'].includes(i.lifecycleState),
  );
  const releasePending = instruments.filter((i) => i.lifecycleState === 'RELEASE_REQUESTED');
  const released = instruments.filter((i) => i.lifecycleState === 'RELEASED');
  const ocrPending = instruments.filter(
    (i) => i.extractionStatus === 'DRAFT_PENDING' || i.extractionStatus === 'EXTRACTION_FAILED',
  );

  let title = 'Financial Governance Dashboard';
  let subtitle = 'Real-time operational overview based on your persisted role and tenant scope.';
  let queueTitle = 'Recent FDR Instruments';
  let queueItems = instruments.slice(0, 6);

  if (isInstitution) {
    title = 'Institutional Operator Dashboard';
    subtitle =
      'Register FDR instruments, upload PDF scans for untrusted extraction, manage claim versions, and initiate release requests.';
    queueTitle = 'Institution Action Queue';
    queueItems = instruments.slice(0, 6);
  } else if (isApprover) {
    title = 'Regulator Approver Dashboard';
    subtitle =
      'Final release authorization requires an independent review, verified bank release evidence, zero discrepancies, and active MFA.';
    queueTitle = 'Pending Final Approvals';
    queueItems = releasePending;
  } else if (isReviewer) {
    title = 'Regulator Reviewer Dashboard';
    subtitle =
      'Perform independent regulatory review of institution release requests and inspect claim-vs-attestation discrepancies.';
    queueTitle = 'Pending Review Queue';
    queueItems = releasePending;
  } else if (isBank) {
    title = 'Bank Verifier Dashboard';
    subtitle =
      'Submit signed independent bank attestations and verified bank release evidence for your assigned institutions.';
    queueTitle = 'Awaiting Bank Release Evidence';
    queueItems = releasePending.length > 0 ? releasePending : instruments.slice(0, 6);
  } else if (isAuditor) {
    title = 'Independent Auditor Dashboard';
    subtitle =
      'Read-only compliance inspection of FDR lifecycles, discrepancies, and SHA-256 hash-chained decision ledger integrity.';
    queueTitle = 'Audited Instruments';
    queueItems = instruments.slice(0, 6);
  } else if (isAdmin) {
    title = 'Platform Administrator Dashboard';
    subtitle =
      'Manage AES-256-GCM bank verifier HMAC keys, user invitations, and role assignments without bypassing financial SoD.';
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title={title}
        subtitle={subtitle}
        actions={
          <>
            {isInstitution && (
              <button
                type="button"
                onClick={() => onNavigate({ page: 'fdrs' })}
                className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white"
              >
                Register FDR / Registry
              </button>
            )}
            {isReviewer && (
              <button
                type="button"
                onClick={() => onNavigate({ page: 'reviews' })}
                className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white"
              >
                Open Review Queue ({releasePending.length})
              </button>
            )}
            {isApprover && (
              <button
                type="button"
                onClick={() => onNavigate({ page: 'approvals' })}
                className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white"
              >
                Open Approval Queue ({releasePending.length})
              </button>
            )}
            {isBank && (
              <button
                type="button"
                onClick={() => onNavigate({ page: 'attestations' })}
                className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white"
              >
                Submit Bank Attestation
              </button>
            )}
            {(isAuditor || isReviewer || isApprover) && (
              <button
                type="button"
                onClick={() => onNavigate({ page: 'ledger' })}
                className="rounded-lg border border-[#E2E8F0] bg-white hover:bg-slate-50 px-3.5 py-2 text-xs font-semibold text-[#14243A]"
              >
                Verify Audit Ledger
              </button>
            )}
          </>
        }
      />

      <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
        <StatCard
          label="Total Instruments"
          value={instruments.length}
          helper="Within your authorized scope"
        />
        <StatCard
          label="Awaiting Attestation"
          value={unattested.length}
          tone={unattested.length > 0 ? 'warning' : 'default'}
          helper="UNATTESTED state"
        />
        <StatCard
          label="Active / Matured"
          value={active.length}
          tone="success"
          helper="Bank-attested deposits"
        />
        <StatCard
          label={isAuditor ? 'Ledger Integrity' : 'Release Pending'}
          value={
            isAuditor && ledgerVerify
              ? ledgerVerify.valid
                ? 'VALID'
                : 'BROKEN'
              : releasePending.length
          }
          tone={
            isAuditor && ledgerVerify
              ? ledgerVerify.valid
                ? 'success'
                : 'danger'
              : releasePending.length > 0
                ? 'info'
                : 'default'
          }
          helper={
            isAuditor && ledgerVerify
              ? `${ledgerVerify.checkedCount} entries checked`
              : `${released.length} released`
          }
        />
      </div>

      {ocrPending.length > 0 && isInstitution && (
        <AlertBanner
          tone="warning"
          title={`${ocrPending.length} instrument(s) require document extraction review or manual claim entry`}
          detail="OCR extraction is untrusted draft data only and never alters bank attestation status."
        />
      )}

      <div className="rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden">
        <div className="flex items-center justify-between border-b border-[#E2E8F0] px-5 py-3.5">
          <h2 className="text-sm font-bold text-[#14243A]">{queueTitle}</h2>
          <button
            type="button"
            onClick={() => onNavigate({ page: 'fdrs' })}
            className="text-xs font-semibold text-[#2563EB] hover:underline"
          >
            View All Instruments
          </button>
        </div>

        {queueItems.length === 0 ? (
          <div className="p-6">
            <EmptyState
              title="No pending items in this queue"
              description="All authorized instruments in this workflow stage are up to date."
              action={
                <button
                  type="button"
                  onClick={() => onNavigate({ page: 'fdrs' })}
                  className="rounded-lg border border-[#E2E8F0] bg-white px-3 py-1.5 text-xs font-semibold text-[#14243A] hover:bg-slate-50"
                >
                  Browse FDR Registry
                </button>
              }
            />
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-[#64748B] border-b border-[#E2E8F0]">
                <tr>
                  <th className="px-5 py-3">FDR Reference</th>
                  <th className="px-5 py-3">Institution</th>
                  <th className="px-5 py-3">Lifecycle State</th>
                  <th className="px-5 py-3">Extraction</th>
                  <th className="px-5 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {queueItems.map((inst) => (
                  <tr key={inst.id} className="hover:bg-slate-50/80 transition">
                    <td className="px-5 py-3 font-semibold text-[#14243A]">
                      {inst.fdrRefNo}
                      <span className="ml-1.5 text-[11px] font-normal text-[#64748B]">
                        #{inst.id}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-[#172033]">{inst.institutionId}</td>
                    <td className="px-5 py-3">
                      <StatusBadge
                        label={inst.lifecycleState}
                        tone={lifecycleTone(inst.lifecycleState)}
                      />
                    </td>
                    <td className="px-5 py-3 text-[#64748B]">{inst.extractionStatus}</td>
                    <td className="px-5 py-3 text-right">
                      <button
                        type="button"
                        onClick={() => onNavigate({ page: 'fdr-detail', id: inst.id })}
                        className="font-semibold text-[#2563EB] hover:underline"
                      >
                        Inspect
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
};
