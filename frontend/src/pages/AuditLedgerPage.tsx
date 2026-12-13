import React, { useCallback, useEffect, useState } from 'react';
import { listLedger, verifyLedger } from '../api';
import type { LedgerEntry, LedgerVerifyResult } from '../types';
import {
  AlertBanner,
  EmptyState,
  ErrorState,
  LoadingSkeleton,
  PageHeader,
  StatCard,
  StatusBadge,
} from '../components/ui/DesignSystem';

export const AuditLedgerPage: React.FC = () => {
  const [verify, setVerify] = useState<LedgerVerifyResult | null>(null);
  const [entries, setEntries] = useState<LedgerEntry[]>([]);
  const [filter, setFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [verifying, setVerifying] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    setErr(null);
    setVerifying(true);
    try {
      const [v, rows] = await Promise.all([verifyLedger(), listLedger()]);
      setVerify(v);
      setEntries(rows);
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Failed to load audit ledger');
    } finally {
      setLoading(false);
      setVerifying(false);
    }
  }, []);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const filtered = entries.filter((e) => {
    const q = filter.trim().toLowerCase();
    if (!q) return true;
    return (
      e.eventType.toLowerCase().includes(q) ||
      String(e.instrumentId).includes(q) ||
      e.entryHash.toLowerCase().includes(q)
    );
  });

  return (
    <div className="space-y-5">
      <PageHeader
        title="Cryptographic Decision Ledger"
        subtitle="Append-only SHA-256 hash-chained audit trail serialized via ledger_head row locking."
        actions={
          <button
            type="button"
            disabled={verifying}
            onClick={loadAll}
            className="rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2 text-xs font-semibold text-white"
          >
            {verifying ? 'Verifying SHA-256 Chain...' : 'Verify Hash Chain'}
          </button>
        }
      />

      {err && <ErrorState message={err} onRetry={loadAll} />}

      {verify && !verify.valid && (
        <AlertBanner
          tone="danger"
          title={`HASH CHAIN INTEGRITY FAILURE — First Broken Entry ID: #${verify.firstBrokenId}`}
          detail={`Checked ${verify.checkedCount} entries. Historical ledger tampering or prev_hash mismatch detected.`}
        />
      )}

      {verify && verify.valid && (
        <AlertBanner
          tone="success"
          title="SHA-256 Hash Chain Verified"
          detail={`All ${verify.checkedCount} ledger entries match SHA256(prev_hash || canonical_event_json) with zero broken links.`}
        />
      )}

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <StatCard
          label="Chain Status"
          value={verify ? (verify.valid ? 'VALID' : 'INVALID') : 'NOT VERIFIED'}
          tone={verify ? (verify.valid ? 'success' : 'danger') : 'default'}
        />
        <StatCard
          label="Entries Verified"
          value={verify?.checkedCount ?? 0}
          helper="Sequential genesis-to-head check"
        />
        <StatCard
          label="First Broken ID"
          value={verify?.firstBrokenId ?? 'None'}
          tone={verify?.firstBrokenId ? 'danger' : 'success'}
        />
      </div>

      {loading ? (
        <LoadingSkeleton rows={5} />
      ) : (
        <div className="rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#E2E8F0] bg-slate-50/70 p-4">
            <h2 className="text-sm font-bold text-[#14243A]">
              Ledger Entries ({filtered.length})
            </h2>
            <input
              type="search"
              aria-label="Filter ledger entries"
              value={filter}
              onChange={(e) => setFilter(e.target.value)}
              placeholder="Filter by event type, instrument ID, or hash..."
              className="w-full sm:w-72 rounded-lg border border-[#E2E8F0] bg-white px-3 py-1.5 text-xs text-[#172033]"
            />
          </div>

          {filtered.length === 0 ? (
            <div className="p-6">
              <EmptyState
                title="No ledger entries recorded yet"
                description="Financial governance decisions, attestations, and rejections will appear here once executed."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-[#64748B] border-b border-[#E2E8F0]">
                  <tr>
                    <th className="px-4 py-3">ID</th>
                    <th className="px-4 py-3">Instrument</th>
                    <th className="px-4 py-3">Event Type</th>
                    <th className="px-4 py-3">Prev Hash</th>
                    <th className="px-4 py-3">Entry Hash</th>
                    <th className="px-4 py-3">Timestamp</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E2E8F0]">
                  {[...filtered].reverse().map((row) => (
                    <tr key={row.id} className="hover:bg-slate-50/80">
                      <td className="px-4 py-3 font-mono text-[#64748B] tabular-nums">#{row.id}</td>
                      <td className="px-4 py-3 font-mono text-[#172033]">FDR #{row.instrumentId}</td>
                      <td className="px-4 py-3">
                        <StatusBadge
                          label={row.eventType}
                          tone={
                            row.eventType.includes('REJECT') || row.eventType.includes('BLOCKED')
                              ? 'danger'
                              : row.eventType.includes('APPROVED') || row.eventType.includes('VERIFIED')
                                ? 'success'
                                : 'info'
                          }
                        />
                      </td>
                      <td className="px-4 py-3 font-mono text-[11px] text-[#64748B]">
                        {row.prevHash.slice(0, 12)}…
                      </td>
                      <td className="px-4 py-3 font-mono text-[11px] text-[#14243A]">
                        {row.entryHash.slice(0, 12)}…
                      </td>
                      <td className="px-4 py-3 text-[#64748B] tabular-nums">
                        {new Date(row.createdAt).toLocaleString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
