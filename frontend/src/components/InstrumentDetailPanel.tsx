import React, { useEffect, useState } from 'react';
import { decideRelease, requestRelease, submitClaim, uploadDocument } from '../api';
import type { DemoRole, InstrumentDetail } from '../types';

interface Props {
  detail: InstrumentDetail | null;
  role: DemoRole;
  onRefresh: () => void;
}

export const InstrumentDetailPanel: React.FC<Props> = ({ detail, role, onRefresh }) => {
  const [bankCode, setBankCode] = useState('HDFC');
  const [amountPaise, setAmountPaise] = useState('5000000');
  const [issueDate, setIssueDate] = useState('2026-01-10');
  const [maturityDate, setMaturityDate] = useState('2027-06-10');
  const [file, setFile] = useState<File | null>(null);
  const [releaseReason, setReleaseReason] = useState('Maturity discharge');
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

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
        role,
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
      const res = await uploadDocument(detail.id, file, role);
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
      await requestRelease(detail.id, releaseReason, role);
      setMessage('Release request recorded.');
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Release request failed');
    }
  }

  async function handleDecision(decision: 'APPROVED' | 'REJECTED') {
    if (!detail) return;
    setError(null);
    setMessage(null);
    try {
      await decideRelease(detail.id, decision, releaseReason, role);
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

      {/* Claim edit & document upload */}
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

      {/* Release controls */}
      <div className="rounded-lg border border-slate-800 bg-slate-950/50 p-3 flex flex-col gap-2">
        <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
          Release Gate Controls
        </h3>
        <div className="flex flex-wrap items-center gap-2">
          <input
            value={releaseReason}
            onChange={(e) => setReleaseReason(e.target.value)}
            placeholder="Release reason"
            className="flex-1 min-w-48 rounded border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs text-slate-100"
          />
          <button
            type="button"
            onClick={handleRequestRelease}
            className="rounded bg-purple-700 hover:bg-purple-600 px-3 py-1.5 text-xs font-medium text-white"
          >
            Request Release (Institution)
          </button>
          <button
            type="button"
            disabled={!releaseGateOpen || role !== 'REGULATOR_APPROVER'}
            onClick={() => handleDecision('APPROVED')}
            title={
              !releaseGateOpen
                ? 'Blocked: requires RELEASE_REQUESTED, valid attestation, and 0 discrepancies'
                : role !== 'REGULATOR_APPROVER'
                  ? 'Switch demo role to REGULATOR_APPROVER'
                  : 'Approve release'
            }
            className="rounded bg-emerald-600 hover:bg-emerald-500 disabled:opacity-40 disabled:cursor-not-allowed px-3 py-1.5 text-xs font-medium text-white"
          >
            Approve Release
          </button>
          <button
            type="button"
            disabled={role !== 'REGULATOR_APPROVER'}
            onClick={() => handleDecision('REJECTED')}
            className="rounded bg-rose-700 hover:bg-rose-600 disabled:opacity-40 px-3 py-1.5 text-xs font-medium text-white"
          >
            Reject Release
          </button>
        </div>
        {!releaseGateOpen && (
          <p className="text-xs text-amber-400">
            Approval disabled in UI: requires state=RELEASE_REQUESTED, accepted attestation, and zero open discrepancies (enforced authoritatively on backend).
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
