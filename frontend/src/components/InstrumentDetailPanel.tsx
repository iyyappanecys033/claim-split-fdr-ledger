import React, { useCallback, useEffect, useState } from 'react';
import {
  decideRelease,
  listReleaseEvidence,
  requestRelease,
  reviewRelease,
  revokeReleaseEvidence,
  submitClaim,
  submitReleaseEvidence,
  uploadDocument,
} from '../api';
import type { InstrumentDetail, ReleaseEvidenceView } from '../types';

interface Props {
  detail: InstrumentDetail | null;
  userRoles: string[];
  onRefresh: () => void;
}

export const InstrumentDetailPanel: React.FC<Props> = ({
  detail,
  userRoles,
  onRefresh,
}) => {
  const canEditClaim = userRoles.includes('INSTITUTION_USER');
  const canRequestRelease = userRoles.includes('INSTITUTION_USER');
  const canReviewRelease = userRoles.includes('REGULATOR_REVIEWER');
  const canSubmitEvidence = userRoles.includes('BANK_VERIFIER');
  const canApproveRelease = userRoles.includes('REGULATOR_APPROVER');

  const [bankCode, setBankCode] = useState('HDFC');
  const [amountPaise, setAmountPaise] = useState('5000000');
  const [issueDate, setIssueDate] = useState('2026-01-10');
  const [maturityDate, setMaturityDate] = useState('2027-06-10');
  const [file, setFile] = useState<File | null>(null);
  const [releaseReason, setReleaseReason] = useState('Maturity discharge');
  const [evType, setEvType] = useState('BANK_RELEASE_CONFIRMATION');
  const [evDigest, setEvDigest] = useState('sha256-bank-discharge-proof');
  const [evidenceList, setEvidenceList] = useState<ReleaseEvidenceView[]>([]);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadEvidence = useCallback(async (id: number) => {
    try {
      const list = await listReleaseEvidence(id);
      setEvidenceList(list);
    } catch {
      setEvidenceList([]);
    }
  }, []);

  useEffect(() => {
    if (detail?.id) {
      loadEvidence(detail.id);
    }
  }, [detail?.id, loadEvidence]);

  useEffect(() => {
    if (detail?.latestClaim) {
      setBankCode(detail.latestClaim.bankCode);
      setAmountPaise(String(detail.latestClaim.amountPaise));
      setIssueDate(detail.latestClaim.issueDate ?? '');
      setMaturityDate(detail.latestClaim.maturityDate);
    }
  }, [detail?.id, detail?.latestClaim?.claimVersion]);

  if (!detail) {
    return (
      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-6 flex items-center justify-center text-sm text-slate-400">
        Select or register an FDR instrument to inspect Claimed vs Attested state.
      </div>
    );
  }

  const claim = detail.latestClaim;
  const att = detail.latestAttestation;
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

  async function handleClaimSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      const saved = await submitClaim(
        detail.id,
        {
          fdrRefNo: detail.fdrRefNo,
          bankCode,
          amountPaise: Number(amountPaise),
          issueDate: issueDate || null,
          maturityDate,
        },
      );
      setMessage(`Saved claim version v${saved.claimVersion} (Attested state untouched).`);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Claim submission failed');
    }
  }

  async function handleUpload(e: React.FormEvent) {
    e.preventDefault();
    if (!detail || !file) return;
    setError(null);
    setMessage(null);
    try {
      const res = await uploadDocument(detail.id, file);
      setMessage(`Uploaded (${res.extractionStatus}). Polling refresh...`);
      onRefresh();
      setTimeout(onRefresh, 1200);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Upload failed');
    }
  }

  async function handleRequestRelease() {
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await requestRelease(detail.id, releaseReason);
      setMessage('Release request recorded.');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Release request failed');
    }
  }

  async function handleReview(decision: 'APPROVED' | 'REJECTED') {
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await reviewRelease(detail.id, decision, releaseReason);
      setMessage(`Independent review recorded: ${decision}.`);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Release review failed');
    }
  }

  async function handleSubmitEvidence(e: React.FormEvent) {
    e.preventDefault();
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await submitReleaseEvidence(detail.id, {
        evidenceType: evType,
        payloadDigest: evDigest,
        notes: 'Submitted via BANK_VERIFIER UI',
      });
      setMessage('Bank release evidence verified and recorded.');
      loadEvidence(detail.id);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Evidence submission failed');
    }
  }

  async function handleRevokeEvidence(evidenceId: number) {
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await revokeReleaseEvidence(detail.id, evidenceId, 'Revoked via UI');
      setMessage(`Revoked evidence #${evidenceId}.`);
      loadEvidence(detail.id);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Evidence revocation failed');
    }
  }

  async function handleDecision(decision: 'APPROVED' | 'REJECTED') {
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await decideRelease(detail.id, decision, releaseReason);
      setMessage(`Release ${decision.toLowerCase()}.`);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Release decision failed');
    }
  }

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 flex flex-col gap-5">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-800 pb-3">
        <div>
          <h2 className="text-base font-semibold text-slate-100">
            {detail.fdrRefNo}{' '}
            <span className="text-xs font-normal text-slate-400">({detail.institutionId})</span>
          </h2>
          <p className="text-xs text-slate-400">
            ID #{detail.id} • Lifecycle: <strong className="text-sky-300">{detail.lifecycleState}</strong> •
            OCR: <strong className="text-slate-200">{detail.extractionStatus}</strong>
          </p>
        </div>
        {detail.openDiscrepancies.length > 0 ? (
          <div className="flex flex-wrap gap-1.5">
            {detail.openDiscrepancies.map((d, idx) => (
              <span
                key={`${d.code}-${idx}`}
                className="rounded-full bg-rose-950 border border-rose-700 px-2.5 py-0.5 text-xs font-semibold text-rose-300"
              >
                {d.code}
              </span>
            ))}
          </div>
        ) : (
          <span className="rounded-full bg-emerald-950 border border-emerald-700 px-2.5 py-0.5 text-xs font-semibold text-emerald-300">
            ZERO DISCREPANCIES
          </span>
        )}
      </div>

      {/* Side-by-side Claimed vs Attested table */}
      <div className="overflow-x-auto">
        <table className="w-full text-sm border border-slate-800 rounded-lg overflow-hidden">
          <thead className="bg-slate-950 text-slate-400 text-xs uppercase">
            <tr>
              <th className="text-left px-3 py-2">Field</th>
              <th className="text-left px-3 py-2">
                Claimed {claim ? `(v${claim.claimVersion} • ${claim.source})` : ''}
              </th>
              <th className="text-left px-3 py-2">OCR Confidence</th>
              <th className="text-left px-3 py-2">
                Attested {att ? `(${att.attestedStatus})` : '(None)'}
              </th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800 bg-slate-950/40">
            <tr>
              <td className="px-3 py-2 font-medium text-slate-300">Bank Code</td>
              <td className="px-3 py-2 text-slate-100">{claim?.bankCode ?? '—'}</td>
              <td className="px-3 py-2">{renderConf(confidenceMap.bank_code)}</td>
              <td className="px-3 py-2 text-emerald-300">{att?.bankCode ?? '—'}</td>
            </tr>
            <tr>
              <td className="px-3 py-2 font-medium text-slate-300">Amount (paise)</td>
              <td className="px-3 py-2 font-mono text-slate-100">
                {claim ? claim.amountPaise.toLocaleString() : '—'}
              </td>
              <td className="px-3 py-2">{renderConf(confidenceMap.amount_paise)}</td>
              <td className="px-3 py-2 font-mono text-emerald-300">
                {att ? att.amountPaise.toLocaleString() : '—'}
              </td>
            </tr>
            <tr>
              <td className="px-3 py-2 font-medium text-slate-300">Maturity Date</td>
              <td className="px-3 py-2 font-mono text-slate-100">{claim?.maturityDate ?? '—'}</td>
              <td className="px-3 py-2">{renderConf(confidenceMap.maturity_date)}</td>
              <td className="px-3 py-2 font-mono text-emerald-300">{att?.maturityDate ?? '—'}</td>
            </tr>
            <tr>
              <td className="px-3 py-2 font-medium text-slate-300">Status</td>
              <td className="px-3 py-2 text-slate-400">ACTIVE (claimed)</td>
              <td className="px-3 py-2 text-slate-500">—</td>
              <td className="px-3 py-2 text-emerald-300">{att?.attestedStatus ?? '—'}</td>
            </tr>
          </tbody>
        </table>
      </div>

      {/* Claim edit & document upload (INSTITUTION_USER only) */}
      {canEditClaim && (
      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        <form onSubmit={handleClaimSubmit} className="rounded-lg border border-slate-800 bg-slate-950/50 p-3 flex flex-col gap-2">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
            Submit / Edit Claim (Creates New Version)
          </h3>
          <div className="grid grid-cols-2 gap-2">
            <input
              value={bankCode}
              onChange={(e) => setBankCode(e.target.value)}
              placeholder="Bank Code"
              className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
              required
            />
            <input
              type="number"
              value={amountPaise}
              onChange={(e) => setAmountPaise(e.target.value)}
              placeholder="Amount (paise)"
              className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
              required
            />
            <input
              type="date"
              value={issueDate}
              onChange={(e) => setIssueDate(e.target.value)}
              className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
            />
            <input
              type="date"
              value={maturityDate}
              onChange={(e) => setMaturityDate(e.target.value)}
              className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
              required
            />
          </div>
          <button
            type="submit"
            className="rounded bg-indigo-600 hover:bg-indigo-500 px-3 py-1.5 text-xs font-medium text-white"
          >
            Save Claim Revision
          </button>
        </form>

        <form onSubmit={handleUpload} className="rounded-lg border border-slate-800 bg-slate-950/50 p-3 flex flex-col gap-2">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
            Upload Scan / PDF (Untrusted OCR Draft)
          </h3>
          <input
            type="file"
            accept=".pdf,.png,.jpg,.jpeg"
            onChange={(e) => setFile(e.target.files?.[0] ?? null)}
            className="text-xs text-slate-300 file:mr-2 file:rounded file:border-0 file:bg-slate-800 file:px-2.5 file:py-1 file:text-xs file:text-slate-200"
          />
          <button
            type="submit"
            disabled={!file}
            className="mt-auto rounded bg-slate-700 hover:bg-slate-600 disabled:opacity-40 px-3 py-1.5 text-xs font-medium text-white"
          >
            Upload Document
          </button>
        </form>
      </div>
      )}

      {/* Three-Person Release Governance & Bank Evidence */}
      <div className="rounded-lg border border-slate-800 bg-slate-950/50 p-3.5 flex flex-col gap-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
            Three-Person Release Governance (Requester ≠ Reviewer ≠ Approver)
          </h3>
          <span className="text-[11px] text-slate-400">
            Active Roles: {userRoles.join(', ') || 'None'}
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <input
            value={releaseReason}
            onChange={(e) => setReleaseReason(e.target.value)}
            placeholder="Governance reason"
            className="flex-1 min-w-48 rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
          />
          {canRequestRelease && (
            <button
              type="button"
              onClick={handleRequestRelease}
              className="rounded bg-purple-700 hover:bg-purple-600 px-3 py-1.5 text-xs font-medium text-white"
            >
              1. Request Release
            </button>
          )}
          {canReviewRelease && (
            <>
              <button
                type="button"
                onClick={() => handleReview('APPROVED')}
                className="rounded bg-sky-700 hover:bg-sky-600 px-3 py-1.5 text-xs font-medium text-white"
              >
                2. Review Approve
              </button>
              <button
                type="button"
                onClick={() => handleReview('REJECTED')}
                className="rounded bg-amber-800 hover:bg-amber-700 px-3 py-1.5 text-xs font-medium text-white"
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
                onClick={() => handleDecision('APPROVED')}
                title={
                  !releaseGateOpen
                    ? 'Requires RELEASE_REQUESTED, valid attestation, and 0 discrepancies'
                    : 'Final approve release'
                }
                className="rounded bg-emerald-600 hover:bg-emerald-500 disabled:opacity-40 disabled:cursor-not-allowed px-3 py-1.5 text-xs font-medium text-white"
              >
                4. Final Approve
              </button>
              <button
                type="button"
                onClick={() => handleDecision('REJECTED')}
                className="rounded bg-rose-700 hover:bg-rose-600 px-3 py-1.5 text-xs font-medium text-white"
              >
                4. Final Reject
              </button>
            </>
          )}
        </div>

        <div className="border-t border-slate-800 pt-3 space-y-2">
          <div className="text-xs font-semibold text-slate-300">
            3. Bank Release Evidence ({evidenceList.length})
          </div>
          {canSubmitEvidence && (
            <form onSubmit={handleSubmitEvidence} className="grid grid-cols-1 sm:grid-cols-3 gap-2">
              <input
                value={evType}
                onChange={(e) => setEvType(e.target.value)}
                placeholder="Evidence Type"
                required
                className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
              />
              <input
                value={evDigest}
                onChange={(e) => setEvDigest(e.target.value)}
                placeholder="Payload SHA-256 Digest"
                required
                className="rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs font-mono text-slate-100"
              />
              <button
                type="submit"
                className="rounded bg-teal-700 hover:bg-teal-600 px-3 py-1.5 text-xs font-medium text-white"
              >
                Submit Bank Evidence
              </button>
            </form>
          )}
          {evidenceList.length > 0 && (
            <div className="space-y-1 max-h-32 overflow-y-auto">
              {evidenceList.map((ev) => (
                <div
                  key={ev.id}
                  className="flex items-center justify-between rounded border border-slate-800 bg-slate-900/70 px-2.5 py-1.5 text-[11px]"
                >
                  <div>
                    <span className="font-semibold text-slate-200">{ev.evidenceType}</span>{' '}
                    <span className="text-slate-400">({ev.verifiedByPrincipal})</span>{' '}
                    <span
                      className={`ml-1 font-semibold ${
                        ev.verificationStatus === 'VERIFIED' ? 'text-emerald-400' : 'text-rose-400'
                      }`}
                    >
                      {ev.verificationStatus}
                    </span>
                  </div>
                  {canSubmitEvidence && ev.verificationStatus === 'VERIFIED' && (
                    <button
                      type="button"
                      onClick={() => handleRevokeEvidence(ev.id)}
                      className="text-rose-400 hover:underline"
                    >
                      Revoke
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>

        {!releaseGateOpen && (
          <p className="text-xs text-amber-400">
            Final release requires state=RELEASE_REQUESTED, accepted attestation, zero open discrepancies, independent review, and verified bank release evidence (enforced authoritatively on backend).
          </p>
        )}
      </div>

      {message && <p className="text-xs text-emerald-400">{message}</p>}
      {error && <p className="text-xs text-rose-400">{error}</p>}
    </div>
  );
};

function renderConf(field?: { confidence: number; status: string }) {
  if (!field) return <span className="text-slate-500 text-xs">—</span>;
  const pct = `${Math.round(field.confidence * 100)}%`;
  const needsReview = field.status === 'NEEDS_REVIEW';
  return (
    <span
      className={`text-xs font-semibold px-2 py-0.5 rounded-full ${
        needsReview
          ? 'bg-amber-950 text-amber-300 border border-amber-700'
          : 'bg-emerald-950 text-emerald-300 border border-emerald-700'
      }`}
    >
      {pct} {needsReview ? 'NEEDS_REVIEW' : 'OK'}
    </span>
  );
}
