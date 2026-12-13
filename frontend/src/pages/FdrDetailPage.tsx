import React, { useCallback, useEffect, useState } from 'react';
import {
  decideRelease,
  getInstrumentDetail,
  listReleaseEvidence,
  requestRelease,
  reviewRelease,
  revokeReleaseEvidence,
  submitClaim,
  submitReleaseEvidence,
  uploadDocument,
} from '../api';
import type { AppRoute } from '../router';
import type { InstrumentDetail, ReleaseEvidenceView } from '../types';
import {
  AlertBanner,
  ConfirmationDialog,
  EmptyState,
  ErrorState,
  LoadingSkeleton,
  PageHeader,
  StatusBadge,
  formatPaiseAsInr,
  lifecycleTone,
} from '../components/ui/DesignSystem';

interface Props {
  instrumentId: number;
  userRoles: string[];
  onNavigate: (route: AppRoute) => void;
  onRefreshList: () => void;
}

type DetailTab = 'COMPARE' | 'DOCUMENTS' | 'CLAIMS' | 'GOVERNANCE';

export const FdrDetailPage: React.FC<Props> = ({
  instrumentId,
  userRoles,
  onNavigate,
  onRefreshList,
}) => {
  const [detail, setDetail] = useState<InstrumentDetail | null>(null);
  const [evidenceList, setEvidenceList] = useState<ReleaseEvidenceView[]>([]);
  const [tab, setTab] = useState<DetailTab>('COMPARE');
  const [loading, setLoading] = useState(true);
  const [loadErr, setLoadErr] = useState<string | null>(null);

  // Forms
  const [bankCode, setBankCode] = useState('HDFC');
  const [amountPaise, setAmountPaise] = useState('5000000');
  const [issueDate, setIssueDate] = useState('2026-01-10');
  const [maturityDate, setMaturityDate] = useState('2027-06-10');
  const [file, setFile] = useState<File | null>(null);
  const [dragOver, setDragOver] = useState(false);

  const [releaseReason, setReleaseReason] = useState('Maturity discharge');
  const [evType, setEvType] = useState('BANK_RELEASE_CONFIRMATION');
  const [evDigest, setEvDigest] = useState('sha256-bank-discharge-proof');

  // Confirmation modal
  const [confirmAction, setConfirmAction] = useState<{
    title: string;
    description: string;
    label: string;
    danger?: boolean;
    run: () => Promise<void>;
  } | null>(null);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  const canEditClaim = userRoles.includes('INSTITUTION_USER');
  const canRequestRelease = userRoles.includes('INSTITUTION_USER');
  const canReviewRelease = userRoles.includes('REGULATOR_REVIEWER');
  const canSubmitEvidence = userRoles.includes('BANK_VERIFIER');
  const canApproveRelease = userRoles.includes('REGULATOR_APPROVER');

  const loadData = useCallback(async () => {
    setLoadErr(null);
    try {
      const d = await getInstrumentDetail(instrumentId);
      setDetail(d);
      if (d.latestClaim) {
        setBankCode(d.latestClaim.bankCode);
        setAmountPaise(String(d.latestClaim.amountPaise));
        setIssueDate(d.latestClaim.issueDate ?? '');
        setMaturityDate(d.latestClaim.maturityDate);
      }
      try {
        const ev = await listReleaseEvidence(instrumentId);
        setEvidenceList(ev);
      } catch {
        setEvidenceList([]);
      }
    } catch (ex) {
      setLoadErr(ex instanceof Error ? ex.message : 'Failed to load instrument');
    } finally {
      setLoading(false);
    }
  }, [instrumentId]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  if (loading) return <LoadingSkeleton rows={6} />;
  if (loadErr || !detail) {
    return (
      <div className="space-y-4">
        <button
          type="button"
          onClick={() => onNavigate({ page: 'fdrs' })}
          className="text-xs font-semibold text-[#2563EB] hover:underline"
        >
          ← Back to FDR Registry
        </button>
        <ErrorState message={loadErr ?? 'Instrument not found'} onRetry={loadData} />
      </div>
    );
  }

  const claim = detail.latestClaim;
  const att = detail.latestAttestation;
  const hasVerifiedEvidence = evidenceList.some((e) => e.verificationStatus === 'VERIFIED');
  const releaseGateOpen =
    detail.lifecycleState === 'RELEASE_REQUESTED' &&
    att !== null &&
    detail.openDiscrepancies.length === 0;

  let confidenceMap: Record<string, { confidence: number; status: string }> = {};
  if (claim?.confidenceJson) {
    try {
      confidenceMap = JSON.parse(claim.confidenceJson);
    } catch {
      // ignore
    }
  }

  async function runGuarded(action: () => Promise<void>) {
    setBusy(true);
    setErr(null);
    setMsg(null);
    try {
      await action();
      await loadData();
      onRefreshList();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Operation failed');
    } finally {
      setBusy(false);
      setConfirmAction(null);
    }
  }

  async function handleUpload(e: React.FormEvent) {
    e.preventDefault();
    if (!file || !detail) return;
    await runGuarded(async () => {
      const res = await uploadDocument(detail.id, file);
      setFile(null);
      setMsg(`Document uploaded (${res.extractionStatus}). Polling extraction status...`);
      setTimeout(loadData, 1500);
    });
  }

  async function handleClaimSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!detail) return;
    await runGuarded(async () => {
      const saved = await submitClaim(detail.id, {
        fdrRefNo: detail.fdrRefNo,
        bankCode: bankCode.trim(),
        amountPaise: Number(amountPaise),
        issueDate: issueDate || null,
        maturityDate,
      });
      setMsg(`Saved Claim Version v${saved.claimVersion}. Independent bank attestation remains untouched.`);
    });
  }

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between">
        <button
          type="button"
          onClick={() => onNavigate({ page: 'fdrs' })}
          className="text-xs font-semibold text-[#2563EB] hover:underline"
        >
          ← Back to FDR Registry
        </button>
      </div>

      <PageHeader
        title={`${detail.fdrRefNo} (${detail.institutionId})`}
        subtitle={`Instrument #${detail.id} • Version ${detail.version} • Extraction: ${detail.extractionStatus}`}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <StatusBadge label={detail.lifecycleState} tone={lifecycleTone(detail.lifecycleState)} />
            {detail.openDiscrepancies.length > 0 ? (
              <StatusBadge
                label={`${detail.openDiscrepancies.length} OPEN DISCREPANCY`}
                tone="danger"
              />
            ) : (
              <StatusBadge label="ZERO DISCREPANCIES" tone="success" />
            )}
          </div>
        }
      />

      {msg && <AlertBanner tone="success" title="Action Completed" detail={msg} />}
      {err && <AlertBanner tone="danger" title="Action Rejected" detail={err} />}

      {/* Sub-navigation tabs */}
      <div className="flex flex-wrap gap-2 border-b border-[#E2E8F0] pb-3">
        {(
          [
            ['COMPARE', 'Claim vs. Bank Attestation'],
            ['DOCUMENTS', `Document & Extraction (${detail.extractionStatus})`],
            ['CLAIMS', `Claim History (${detail.claimHistory.length})`],
            ['GOVERNANCE', '3-Person Release Governance'],
          ] as [DetailTab, string][]
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            onClick={() => setTab(key)}
            className={`rounded-lg px-3.5 py-2 text-xs font-semibold transition ${
              tab === key
                ? 'bg-[#14243A] text-white'
                : 'bg-white border border-[#E2E8F0] text-[#64748B] hover:text-[#172033]'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {tab === 'COMPARE' && (
        <div className="space-y-5">
          {detail.openDiscrepancies.length > 0 && (
            <AlertBanner
              tone="danger"
              title="Open Discrepancies Detected"
              detail={detail.openDiscrepancies
                .map((d) => `${d.code} (Claimed: ${d.claimedVal ?? '—'} vs Attested: ${d.attestedVal ?? '—'})`)
                .join(' • ')}
            />
          )}

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            {/* Left: Institution-Submitted Claim */}
            <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3">
              <div className="flex items-center justify-between border-b border-[#E2E8F0] pb-3">
                <div>
                  <h2 className="text-sm font-bold text-[#14243A]">Institution-Submitted Claim</h2>
                  <p className="text-[11px] text-[#64748B]">
                    {claim ? `Version v${claim.claimVersion} • Source: ${claim.source}` : 'No claim submitted yet'}
                  </p>
                </div>
                <StatusBadge
                  label={claim?.needsReview ? 'NEEDS REVIEW' : 'UNTRUSTED CLAIM'}
                  tone={claim?.needsReview ? 'warning' : 'neutral'}
                />
              </div>
              <dl className="divide-y divide-[#E2E8F0] text-xs">
                <CompareRow label="Bank Code" value={claim?.bankCode} />
                <CompareRow
                  label="Principal Amount"
                  value={claim ? `${formatPaiseAsInr(claim.amountPaise)} (${claim.amountPaise} paise)` : undefined}
                  mono
                />
                <CompareRow label="Issue Date" value={claim?.issueDate ?? undefined} mono />
                <CompareRow label="Maturity Date" value={claim?.maturityDate} mono />
              </dl>
            </div>

            {/* Right: Independent Bank Attestation */}
            <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3">
              <div className="flex items-center justify-between border-b border-[#E2E8F0] pb-3">
                <div>
                  <h2 className="text-sm font-bold text-[#14243A]">Independent Bank Attestation</h2>
                  <p className="text-[11px] text-[#64748B]">
                    {att ? `As of ${new Date(att.asOfTs).toLocaleString()}` : 'No bank attestation received'}
                  </p>
                </div>
                <StatusBadge
                  label={att ? `ATTESTED: ${att.attestedStatus}` : 'MISSING ATTESTATION'}
                  tone={att ? 'success' : 'danger'}
                />
              </div>
              <dl className="divide-y divide-[#E2E8F0] text-xs">
                <CompareRow
                  label="Bank Code"
                  value={att?.bankCode}
                  mismatch={!!(claim && att && claim.bankCode !== att.bankCode)}
                />
                <CompareRow
                  label="Principal Amount"
                  value={att ? `${formatPaiseAsInr(att.amountPaise)} (${att.amountPaise} paise)` : undefined}
                  mono
                  mismatch={!!(claim && att && claim.amountPaise !== att.amountPaise)}
                />
                <CompareRow label="Issue Date" value={att?.issueDate ?? undefined} mono />
                <CompareRow
                  label="Maturity Date"
                  value={att?.maturityDate}
                  mono
                  mismatch={!!(claim && att && claim.maturityDate !== att.maturityDate)}
                />
              </dl>
            </div>
          </div>
        </div>
      )}

      {tab === 'DOCUMENTS' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
          <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-4">
            <div>
              <h2 className="text-sm font-bold text-[#14243A]">Upload FDR Document (PDF, PNG, JPEG)</h2>
              <p className="text-xs text-[#64748B] mt-0.5">
                Processed asynchronously by isolated FastAPI extractor (max 10 MB, magic-byte validated; text-stream PDFs recommended for extraction).
              </p>
            </div>

            {canEditClaim ? (
              <form onSubmit={handleUpload} className="space-y-3">
                <div
                  onDragOver={(e) => {
                    e.preventDefault();
                    setDragOver(true);
                  }}
                  onDragLeave={() => setDragOver(false)}
                  onDrop={(e) => {
                    e.preventDefault();
                    setDragOver(false);
                    if (e.dataTransfer.files?.[0]) setFile(e.dataTransfer.files[0]);
                  }}
                  className={`rounded-xl border-2 border-dashed p-6 text-center transition ${
                    dragOver ? 'border-[#2563EB] bg-blue-50/50' : 'border-[#CBD5E1] bg-[#F5F7FA]'
                  }`}
                >
                  <input
                    type="file"
                    aria-label="Select FDR document (PDF, PNG, or JPEG)"
                    accept="application/pdf,image/png,image/jpeg,.pdf,.png,.jpg,.jpeg"
                    onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                    className="block w-full text-xs text-[#64748B] file:mr-3 file:rounded-lg file:border-0 file:bg-[#14243A] file:px-3 py-1.5 file:text-xs file:font-semibold file:text-white"
                  />
                  {file && (
                    <p className="mt-2 text-xs font-medium text-[#14243A]">
                      Selected: {file.name} ({Math.round(file.size / 1024)} KB)
                    </p>
                  )}
                </div>
                <button
                  type="submit"
                  disabled={!file || busy}
                  className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 disabled:cursor-not-allowed px-4 py-2 text-xs font-semibold text-white transition"
                >
                  {busy ? 'Uploading...' : 'Upload Document for Extraction'}
                </button>
              </form>
            ) : (
              <AlertBanner
                tone="info"
                title="Read-Only Document View"
                detail="Only INSTITUTION_USER accounts may upload FDR documents."
              />
            )}
          </div>

          <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3">
            <div className="flex items-center justify-between border-b border-[#E2E8F0] pb-3">
              <div>
                <h2 className="text-sm font-bold text-[#14243A]">
                  Extracted Draft Information — Not Bank Attested
                </h2>
                <p className="text-[11px] text-[#64748B]">
                  Fields with confidence below 85% are automatically flagged NEEDS_REVIEW.
                </p>
              </div>
              <StatusBadge label={detail.extractionStatus} tone="info" />
            </div>

            {Object.keys(confidenceMap).length === 0 ? (
              <EmptyState
                title="No extraction confidence metadata"
                description="Upload a PDF document to inspect untrusted OCR field confidence scores."
              />
            ) : (
              <div className="divide-y divide-[#E2E8F0] text-xs">
                {Object.entries(confidenceMap).map(([field, meta]) => (
                  <div key={field} className="flex items-center justify-between py-2.5">
                    <span className="font-mono font-medium text-[#172033]">{field}</span>
                    <div className="flex items-center gap-2">
                      <span className="tabular-nums text-[#64748B]">
                        {Math.round(meta.confidence * 100)}%
                      </span>
                      <StatusBadge
                        label={meta.status === 'NEEDS_REVIEW' ? 'NEEDS_REVIEW' : 'OK'}
                        tone={meta.status === 'NEEDS_REVIEW' ? 'warning' : 'success'}
                      />
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {tab === 'CLAIMS' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
          {canEditClaim && (
            <form
              onSubmit={handleClaimSubmit}
              className="lg:col-span-5 rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3"
            >
              <h2 className="text-sm font-bold text-[#14243A]">Submit New Claim Version</h2>
              <p className="text-xs text-[#64748B]">
                Creates <code>claim_version = max + 1</code>. Historical versions remain immutable.
              </p>
              <div>
                <label className="block text-xs font-semibold text-[#14243A] mb-1">Bank Code *</label>
                <input
                  required
                  value={bankCode}
                  onChange={(e) => setBankCode(e.target.value)}
                  className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-[#14243A] mb-1">
                  Amount (Paise) *
                </label>
                <input
                  type="number"
                  min={1}
                  required
                  value={amountPaise}
                  onChange={(e) => setAmountPaise(e.target.value)}
                  className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono text-[#172033]"
                />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block text-xs font-semibold text-[#14243A] mb-1">Issue Date</label>
                  <input
                    type="date"
                    value={issueDate}
                    onChange={(e) => setIssueDate(e.target.value)}
                    className="w-full rounded-lg border border-[#E2E8F0] px-2.5 py-2 text-xs text-[#172033]"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-[#14243A] mb-1">
                    Maturity Date *
                  </label>
                  <input
                    type="date"
                    required
                    value={maturityDate}
                    onChange={(e) => setMaturityDate(e.target.value)}
                    className="w-full rounded-lg border border-[#E2E8F0] px-2.5 py-2 text-xs text-[#172033]"
                  />
                </div>
              </div>
              <button
                type="submit"
                disabled={busy}
                className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2 text-xs font-semibold text-white"
              >
                Save Claim Revision
              </button>
            </form>
          )}

          <div
            className={`${
              canEditClaim ? 'lg:col-span-7' : 'lg:col-span-12'
            } rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden`}
          >
            <div className="border-b border-[#E2E8F0] px-5 py-3.5">
              <h2 className="text-sm font-bold text-[#14243A]">Claim Version History</h2>
            </div>
            {detail.claimHistory.length === 0 ? (
              <div className="p-6">
                <EmptyState
                  title="No claim versions yet"
                  description="Submit a manual claim or upload a PDF document to create claim v1."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 text-[11px] font-semibold uppercase text-[#64748B] border-b border-[#E2E8F0]">
                    <tr>
                      <th className="px-4 py-2.5">Ver</th>
                      <th className="px-4 py-2.5">Source</th>
                      <th className="px-4 py-2.5">Bank</th>
                      <th className="px-4 py-2.5">Amount</th>
                      <th className="px-4 py-2.5">Maturity</th>
                      <th className="px-4 py-2.5">Created</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#E2E8F0]">
                    {detail.claimHistory.map((c) => (
                      <tr key={c.id}>
                        <td className="px-4 py-2.5 font-mono font-bold">v{c.claimVersion}</td>
                        <td className="px-4 py-2.5">
                          <StatusBadge
                            label={c.source}
                            tone={c.source === 'EXTRACTOR' ? 'warning' : 'info'}
                          />
                        </td>
                        <td className="px-4 py-2.5">{c.bankCode}</td>
                        <td className="px-4 py-2.5 tabular-nums font-mono">
                          {formatPaiseAsInr(c.amountPaise)}
                        </td>
                        <td className="px-4 py-2.5 tabular-nums font-mono">{c.maturityDate}</td>
                        <td className="px-4 py-2.5 text-[#64748B] tabular-nums">
                          {new Date(c.createdAt).toLocaleString()}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}

      {tab === 'GOVERNANCE' && (
        <div className="space-y-5">
          {/* Governance prerequisites banner */}
          <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
            <GatePill label="Attestation Valid" ok={att !== null} />
            <GatePill label="Zero Discrepancies" ok={detail.openDiscrepancies.length === 0} />
            <GatePill label="Release Requested" ok={detail.lifecycleState === 'RELEASE_REQUESTED' || detail.lifecycleState === 'RELEASED'} />
            <GatePill label="Bank Evidence Verified" ok={hasVerifiedEvidence} />
          </div>

          <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-4">
            <h2 className="text-sm font-bold text-[#14243A]">
              Three-Person Release Governance (Requester ≠ Reviewer ≠ Approver)
            </h2>

            <div className="flex flex-wrap items-center gap-2.5">
              <input
                value={releaseReason}
                onChange={(e) => setReleaseReason(e.target.value)}
                placeholder="Governance reason / decision notes"
                className="flex-1 min-w-56 rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
              />

              {canRequestRelease && (
                <button
                  type="button"
                  onClick={() =>
                    setConfirmAction({
                      title: 'Confirm Release Request',
                      description: `Initiate release governance workflow for ${detail.fdrRefNo}?`,
                      label: 'Request Release',
                      run: async () => {
                        await requestRelease(detail.id, releaseReason);
                        setMsg('Release request submitted.');
                      },
                    })
                  }
                  className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3.5 py-2 text-xs font-semibold text-white"
                >
                  1. Request Release
                </button>
              )}

              {canReviewRelease && (
                <>
                  <button
                    type="button"
                    onClick={() =>
                      setConfirmAction({
                        title: 'Confirm Independent Review Approval',
                        description: `Approve regulatory review for ${detail.fdrRefNo}?`,
                        label: 'Approve Review',
                        run: async () => {
                          await reviewRelease(detail.id, 'APPROVED', releaseReason);
                          setMsg('Independent review approved.');
                        },
                      })
                    }
                    className="rounded-lg bg-[#0369A1] hover:bg-sky-800 px-3.5 py-2 text-xs font-semibold text-white"
                  >
                    2. Review Approve
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setConfirmAction({
                        title: 'Confirm Independent Review Rejection',
                        description: `Reject regulatory review for ${detail.fdrRefNo}?`,
                        label: 'Reject Review',
                        danger: true,
                        run: async () => {
                          await reviewRelease(detail.id, 'REJECTED', releaseReason);
                          setMsg('Independent review rejected.');
                        },
                      })
                    }
                    className="rounded-lg bg-[#D97706] hover:bg-amber-700 px-3.5 py-2 text-xs font-semibold text-white"
                  >
                    2. Review Reject
                  </button>
                </>
              )}

              {canApproveRelease && (
                <>
                  <button
                    type="button"
                    disabled={!releaseGateOpen}
                    onClick={() =>
                      setConfirmAction({
                        title: 'Confirm Final Release Approval',
                        description: `Transition ${detail.fdrRefNo} to RELEASED? Backend will revalidate 3 distinct active actors, bank attestation, release evidence, and zero discrepancies.`,
                        label: 'Final Approve Release',
                        run: async () => {
                          await decideRelease(detail.id, 'APPROVED', releaseReason);
                          setMsg('Instrument transitioned to RELEASED.');
                        },
                      })
                    }
                    className="rounded-lg bg-[#15803D] hover:bg-emerald-800 disabled:opacity-40 disabled:cursor-not-allowed px-3.5 py-2 text-xs font-semibold text-white"
                  >
                    4. Final Approve
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setConfirmAction({
                        title: 'Confirm Final Release Rejection',
                        description: `Reject final release for ${detail.fdrRefNo}?`,
                        label: 'Final Reject',
                        danger: true,
                        run: async () => {
                          await decideRelease(detail.id, 'REJECTED', releaseReason);
                          setMsg('Final release rejected.');
                        },
                      })
                    }
                    className="rounded-lg bg-[#DC2626] hover:bg-red-700 px-3.5 py-2 text-xs font-semibold text-white"
                  >
                    4. Final Reject
                  </button>
                </>
              )}
            </div>

            {/* Bank Release Evidence section */}
            <div className="border-t border-[#E2E8F0] pt-4 space-y-3">
              <div className="text-xs font-bold text-[#14243A]">
                3. Independent Bank Release Evidence ({evidenceList.length})
              </div>
              {canSubmitEvidence && (
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    runGuarded(async () => {
                      await submitReleaseEvidence(detail.id, {
                        evidenceType: evType,
                        payloadDigest: evDigest,
                      });
                      setMsg('Bank release evidence verified and persisted.');
                    });
                  }}
                  className="grid grid-cols-1 sm:grid-cols-3 gap-2"
                >
                  <input
                    value={evType}
                    onChange={(e) => setEvType(e.target.value)}
                    placeholder="Evidence Type"
                    required
                    className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <input
                    value={evDigest}
                    onChange={(e) => setEvDigest(e.target.value)}
                    placeholder="Payload SHA-256 Digest"
                    required
                    className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono text-[#172033]"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="rounded-lg bg-[#0369A1] hover:bg-sky-800 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Submit Bank Evidence
                  </button>
                </form>
              )}

              {evidenceList.length === 0 ? (
                <p className="text-xs text-[#64748B]">No bank release evidence submitted yet.</p>
              ) : (
                <div className="space-y-2">
                  {evidenceList.map((ev) => (
                    <div
                      key={ev.id}
                      className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#E2E8F0] bg-[#F5F7FA] px-3 py-2 text-xs"
                    >
                      <div>
                        <span className="font-semibold text-[#14243A]">{ev.evidenceType}</span>
                        <span className="ml-2 text-[#64748B]">by {ev.verifiedByPrincipal}</span>
                      </div>
                      <div className="flex items-center gap-2">
                        <StatusBadge
                          label={ev.verificationStatus}
                          tone={ev.verificationStatus === 'VERIFIED' ? 'success' : 'danger'}
                        />
                        {canSubmitEvidence && ev.verificationStatus === 'VERIFIED' && (
                          <button
                            type="button"
                            onClick={() =>
                              runGuarded(async () => {
                                await revokeReleaseEvidence(detail.id, ev.id, 'Revoked via UI');
                                setMsg(`Evidence #${ev.id} revoked.`);
                              })
                            }
                            className="text-xs font-semibold text-[#DC2626] hover:underline"
                          >
                            Revoke
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      <ConfirmationDialog
        open={confirmAction !== null}
        title={confirmAction?.title ?? ''}
        description={confirmAction?.description ?? ''}
        confirmLabel={confirmAction?.label ?? 'Confirm'}
        danger={confirmAction?.danger}
        busy={busy}
        onCancel={() => setConfirmAction(null)}
        onConfirm={() => {
          if (confirmAction) runGuarded(confirmAction.run);
        }}
      />
    </div>
  );
};

function CompareRow({
  label,
  value,
  mono,
  mismatch,
}: {
  label: string;
  value?: string;
  mono?: boolean;
  mismatch?: boolean;
}) {
  return (
    <div className="flex items-center justify-between py-2.5 gap-4">
      <dt className="text-[#64748B] font-medium">{label}</dt>
      <dd
        className={`text-right ${mono ? 'font-mono tabular-nums' : ''} ${
          mismatch ? 'font-bold text-[#DC2626]' : 'font-semibold text-[#172033]'
        }`}
      >
        {value ?? '—'} {mismatch ? '(MISMATCH)' : ''}
      </dd>
    </div>
  );
}

function GatePill({ label, ok }: { label: string; ok: boolean }) {
  return (
    <div
      className={`rounded-xl border px-3 py-2 text-xs font-semibold flex items-center justify-between ${
        ok
          ? 'border-emerald-200 bg-emerald-50 text-[#15803D]'
          : 'border-amber-200 bg-amber-50 text-[#92400E]'
      }`}
    >
      <span>{label}</span>
      <span>{ok ? 'PASS' : 'PENDING'}</span>
    </div>
  );
}
