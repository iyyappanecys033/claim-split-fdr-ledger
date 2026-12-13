import React, { useState } from 'react';
import { canonicalAttestationJson, hmacSha256Hex, sendAttestation } from '../api';
import type { AppRoute } from '../router';
import type { AttestationPayload, InstrumentSummary } from '../types';
import {
  AlertBanner,
  EmptyState,
  PageHeader,
  StatusBadge,
  lifecycleTone,
} from '../components/ui/DesignSystem';

export const GovernanceQueuePage: React.FC<{
  title: string;
  subtitle: string;
  instruments: InstrumentSummary[];
  filterMode: 'RELEASE_REQUESTED' | 'ACTIVE_OR_UNATTESTED' | 'ALL';
  onNavigate: (route: AppRoute) => void;
}> = ({ title, subtitle, instruments, filterMode, onNavigate }) => {
  const rows = instruments.filter((i) => {
    if (filterMode === 'RELEASE_REQUESTED') return i.lifecycleState === 'RELEASE_REQUESTED';
    if (filterMode === 'ACTIVE_OR_UNATTESTED') {
      return i.lifecycleState === 'UNATTESTED' || i.lifecycleState === 'ACTIVE';
    }
    return true;
  });

  return (
    <div className="space-y-5">
      <PageHeader title={title} subtitle={subtitle} />
      <div className="rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden">
        {rows.length === 0 ? (
          <div className="p-6">
            <EmptyState
              title="Queue is currently empty"
              description="No FDR instruments currently require action in this workflow stage."
            />
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase text-[#64748B] border-b border-[#E2E8F0]">
                <tr>
                  <th className="px-4 py-3">ID</th>
                  <th className="px-4 py-3">FDR Reference</th>
                  <th className="px-4 py-3">Institution</th>
                  <th className="px-4 py-3">Lifecycle State</th>
                  <th className="px-4 py-3 text-right">Open Workspace</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {rows.map((inst) => (
                  <tr key={inst.id} className="hover:bg-slate-50/80">
                    <td className="px-4 py-3 font-mono text-[#64748B]">#{inst.id}</td>
                    <td className="px-4 py-3 font-semibold text-[#14243A]">{inst.fdrRefNo}</td>
                    <td className="px-4 py-3">{inst.institutionId}</td>
                    <td className="px-4 py-3">
                      <StatusBadge
                        label={inst.lifecycleState}
                        tone={lifecycleTone(inst.lifecycleState)}
                      />
                    </td>
                    <td className="px-4 py-3 text-right">
                      <button
                        type="button"
                        onClick={() => onNavigate({ page: 'fdr-detail', id: inst.id })}
                        className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3 py-1 text-xs font-semibold text-white"
                      >
                        Open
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

export const AttestationConsolePage: React.FC<{
  instruments: InstrumentSummary[];
  onRefresh: () => void;
}> = ({ instruments, onRefresh }) => {
  const [instrumentId, setInstrumentId] = useState(
    instruments[0]?.id ? String(instruments[0].id) : '',
  );
  const [bankKeyId, setBankKeyId] = useState('');
  const [secret, setSecret] = useState('');
  const [bankCode, setBankCode] = useState('HDFC');
  const [amountPaise, setAmountPaise] = useState('5000000');
  const [maturityDate, setMaturityDate] = useState('2027-06-10');
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const payload: AttestationPayload = {
        instrumentId: Number(instrumentId),
        asOfTs: new Date().toISOString(),
        bankCode: bankCode.trim(),
        amountPaise: Number(amountPaise),
        issueDate: '2026-01-10',
        maturityDate,
        attestedStatus: 'ACTIVE',
      };
      const canonical = canonicalAttestationJson(payload);
      const sig = await hmacSha256Hex(secret.trim(), canonical);
      const res = await sendAttestation(
        payload,
        sig,
        `idem-${instrumentId}-${Date.now()}`,
        bankKeyId.trim(),
      );
      setMsg(`Attestation accepted: ${JSON.stringify(res)}`);
      onRefresh();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Attestation submission failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-5">
      <PageHeader
        title="Independent Bank Attestation"
        subtitle="Submit HMAC-SHA256 signed bank confirmations using a provisioned X-Bank-Key-Id."
      />
      {msg && <AlertBanner tone="success" title="Attestation Accepted" detail={msg} />}
      {err && <AlertBanner tone="danger" title="Attestation Rejected" detail={err} />}

      <form
        onSubmit={handleSubmit}
        className="rounded-xl border border-[#E2E8F0] bg-white p-6 shadow-xs space-y-4 max-w-2xl"
      >
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div>
            <label className="block text-xs font-semibold text-[#14243A] mb-1">
              Instrument ID *
            </label>
            <input
              type="number"
              required
              value={instrumentId}
              onChange={(e) => setInstrumentId(e.target.value)}
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-[#14243A] mb-1">
              X-Bank-Key-Id *
            </label>
            <input
              required
              value={bankKeyId}
              onChange={(e) => setBankKeyId(e.target.value)}
              placeholder="e.g. hdfc-key-1"
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-[#14243A] mb-1">
              Bank Code *
            </label>
            <input
              required
              value={bankCode}
              onChange={(e) => setBankCode(e.target.value)}
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-[#14243A] mb-1">
              Attested Amount (Paise) *
            </label>
            <input
              type="number"
              required
              value={amountPaise}
              onChange={(e) => setAmountPaise(e.target.value)}
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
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
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-[#14243A] mb-1">
              Bank Key HMAC Secret *
            </label>
            <input
              type="password"
              required
              value={secret}
              onChange={(e) => setSecret(e.target.value)}
              placeholder="Provided at key provisioning"
              className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
            />
          </div>
        </div>
        <button
          type="submit"
          disabled={busy}
          className="rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2 text-xs font-semibold text-white"
        >
          {busy ? 'Signing & Submitting...' : 'Sign & Submit Attestation'}
        </button>
      </form>
    </div>
  );
};
