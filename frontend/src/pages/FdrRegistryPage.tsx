import React, { useMemo, useState } from 'react';
import { registerInstrument } from '../api';
import type { AppRoute } from '../router';
import type { InstrumentSummary } from '../types';
import {
  AlertBanner,
  ConfirmationDialog,
  EmptyState,
  PageHeader,
  StatusBadge,
  lifecycleTone,
} from '../components/ui/DesignSystem';

interface Props {
  instruments: InstrumentSummary[];
  canCreate: boolean;
  onNavigate: (route: AppRoute) => void;
  onRefresh: () => void;
}

export const FdrRegistryPage: React.FC<Props> = ({
  instruments,
  canCreate,
  onNavigate,
  onRefresh,
}) => {
  const [search, setSearch] = useState('');
  const [stateFilter, setStateFilter] = useState('ALL');
  const [sortAsc, setSortAsc] = useState(false);
  const [page, setPage] = useState(1);
  const pageSize = 10;

  // Register drawer/modal state
  const [showRegister, setShowRegister] = useState(false);
  const [institutionId, setInstitutionId] = useState('INST-001');
  const [fdrRefNo, setFdrRefNo] = useState('');
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = instruments.filter((i) => {
      const okState = stateFilter === 'ALL' || i.lifecycleState === stateFilter;
      const okQuery =
        !q ||
        i.fdrRefNo.toLowerCase().includes(q) ||
        i.institutionId.toLowerCase().includes(q) ||
        String(i.id).includes(q);
      return okState && okQuery;
    });
    return [...list].sort((a, b) => (sortAsc ? a.id - b.id : b.id - a.id));
  }, [instruments, search, stateFilter, sortAsc]);

  const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const paged = filtered.slice((page - 1) * pageSize, page * pageSize);

  async function executeRegister() {
    setBusy(true);
    setErr(null);
    setMsg(null);
    try {
      const created = await registerInstrument(institutionId.trim(), fdrRefNo.trim());
      setConfirmOpen(false);
      setShowRegister(false);
      setFdrRefNo('');
      setMsg(`Registered ${created.fdrRefNo} (#${created.id}) in UNATTESTED state.`);
      onRefresh();
      onNavigate({ page: 'fdr-detail', id: created.id });
    } catch (ex) {
      setConfirmOpen(false);
      setErr(ex instanceof Error ? ex.message : 'Registration failed');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-5">
      <PageHeader
        title="FDR Registry"
        subtitle="Institutional Fixed Deposit Receipt instruments scoped to your authorized access."
        actions={
          canCreate && (
            <button
              type="button"
              onClick={() => {
                setShowRegister((s) => !s);
                setErr(null);
              }}
              className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white"
            >
              {showRegister ? 'Close Registration' : '+ Register FDR'}
            </button>
          )
        }
      />

      {msg && <AlertBanner tone="success" title="Success" detail={msg} />}
      {err && <AlertBanner tone="danger" title="Registration Error" detail={err} />}

      {canCreate && showRegister && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            setConfirmOpen(true);
          }}
          className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-4"
        >
          <div>
            <h2 className="text-sm font-bold text-[#14243A]">Register New FDR Instrument</h2>
            <p className="text-xs text-[#64748B] mt-0.5">
              Initializes <code>lifecycle_state = UNATTESTED</code>. Registration does not establish bank verification.
            </p>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div>
              <label htmlFor="reg-inst" className="block text-xs font-semibold text-[#14243A] mb-1">
                Institution Code *
              </label>
              <input
                id="reg-inst"
                required
                value={institutionId}
                onChange={(e) => setInstitutionId(e.target.value)}
                placeholder="INST-001"
                className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-sm text-[#172033]"
              />
            </div>
            <div>
              <label htmlFor="reg-ref" className="block text-xs font-semibold text-[#14243A] mb-1">
                FDR Reference Number *
              </label>
              <input
                id="reg-ref"
                required
                value={fdrRefNo}
                onChange={(e) => setFdrRefNo(e.target.value)}
                placeholder="FDR-2026-001"
                className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-sm text-[#172033]"
              />
            </div>
          </div>
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setShowRegister(false)}
              className="rounded-lg border border-[#E2E8F0] px-3.5 py-2 text-xs font-semibold text-[#14243A]"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white"
            >
              Continue to Confirm
            </button>
          </div>
        </form>
      )}

      <div className="rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#E2E8F0] p-4 bg-slate-50/70">
          <input
            type="search"
            aria-label="Search FDR instruments"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
            placeholder="Search by FDR reference, institution, or ID..."
            className="w-full sm:w-72 rounded-lg border border-[#E2E8F0] bg-white px-3 py-1.5 text-xs text-[#172033]"
          />
          <div className="flex items-center gap-2">
            <select
              value={stateFilter}
              onChange={(e) => {
                setStateFilter(e.target.value);
                setPage(1);
              }}
              className="rounded-lg border border-[#E2E8F0] bg-white px-2.5 py-1.5 text-xs text-[#172033]"
              aria-label="Filter by lifecycle state"
            >
              <option value="ALL">All Lifecycle States</option>
              <option value="UNATTESTED">UNATTESTED</option>
              <option value="ACTIVE">ACTIVE</option>
              <option value="EXPIRING_SOON">EXPIRING_SOON</option>
              <option value="MATURED">MATURED</option>
              <option value="RENEWED">RENEWED</option>
              <option value="RELEASE_REQUESTED">RELEASE_REQUESTED</option>
              <option value="RELEASED">RELEASED</option>
            </select>
            <button
              type="button"
              onClick={() => setSortAsc((s) => !s)}
              className="rounded-lg border border-[#E2E8F0] bg-white px-2.5 py-1.5 text-xs font-medium text-[#14243A] hover:bg-slate-50"
            >
              Sort: {sortAsc ? 'Oldest' : 'Newest'}
            </button>
          </div>
        </div>

        {paged.length === 0 ? (
          <div className="p-6">
            <EmptyState
              title="No FDR instruments match your filter"
              description="Adjust your search query or register a new FDR instrument if your role permits."
            />
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-slate-50 text-[11px] font-semibold uppercase tracking-wider text-[#64748B] border-b border-[#E2E8F0]">
                <tr>
                  <th className="px-4 py-3">ID</th>
                  <th className="px-4 py-3">FDR Reference</th>
                  <th className="px-4 py-3">Institution</th>
                  <th className="px-4 py-3">Lifecycle State</th>
                  <th className="px-4 py-3">Extraction Status</th>
                  <th className="px-4 py-3">Created</th>
                  <th className="px-4 py-3 text-right">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#E2E8F0]">
                {paged.map((inst) => (
                  <tr key={inst.id} className="hover:bg-slate-50/80 transition">
                    <td className="px-4 py-3 font-mono text-[#64748B] tabular-nums">#{inst.id}</td>
                    <td className="px-4 py-3 font-semibold text-[#14243A]">{inst.fdrRefNo}</td>
                    <td className="px-4 py-3 text-[#172033]">{inst.institutionId}</td>
                    <td className="px-4 py-3">
                      <StatusBadge
                        label={inst.lifecycleState}
                        tone={lifecycleTone(inst.lifecycleState)}
                      />
                    </td>
                    <td className="px-4 py-3 text-[#64748B]">{inst.extractionStatus}</td>
                    <td className="px-4 py-3 text-[#64748B] tabular-nums">
                      {new Date(inst.createdAt).toLocaleDateString()}
                    </td>
                    <td className="px-4 py-3 text-right">
                      <button
                        type="button"
                        onClick={() => onNavigate({ page: 'fdr-detail', id: inst.id })}
                        className="rounded-md border border-[#E2E8F0] bg-white px-2.5 py-1 text-xs font-semibold text-[#2563EB] hover:bg-slate-50"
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

        {totalPages > 1 && (
          <div className="flex items-center justify-between border-t border-[#E2E8F0] px-4 py-3 text-xs text-[#64748B]">
            <span>
              Page {page} of {totalPages} ({filtered.length} total)
            </span>
            <div className="flex gap-1.5">
              <button
                type="button"
                disabled={page <= 1}
                onClick={() => setPage((p) => p - 1)}
                className="rounded border border-[#E2E8F0] px-2.5 py-1 disabled:opacity-40"
              >
                Previous
              </button>
              <button
                type="button"
                disabled={page >= totalPages}
                onClick={() => setPage((p) => p + 1)}
                className="rounded border border-[#E2E8F0] px-2.5 py-1 disabled:opacity-40"
              >
                Next
              </button>
            </div>
          </div>
        )}
      </div>

      <ConfirmationDialog
        open={confirmOpen}
        title="Confirm FDR Registration"
        description={`Register FDR '${fdrRefNo}' under institution '${institutionId}'? Initial lifecycle state will be UNATTESTED until an independent bank attestation is verified.`}
        confirmLabel="Confirm Registration"
        busy={busy}
        onCancel={() => setConfirmOpen(false)}
        onConfirm={executeRegister}
      />
    </div>
  );
};
