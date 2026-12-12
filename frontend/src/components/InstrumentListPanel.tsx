import React, { useMemo, useState } from 'react';
import { registerInstrument } from '../api';
import type { InstrumentSummary } from '../types';

interface Props {
  instruments: InstrumentSummary[];
  selectedId: number | null;
  canCreate: boolean;
  onSelect: (id: number) => void;
  onCreated: (created: InstrumentSummary) => void;
}

const STATE_BADGE: Record<string, string> = {
  UNATTESTED: 'bg-slate-700 text-slate-200',
  ACTIVE: 'bg-emerald-900/70 text-emerald-300 border border-emerald-700',
  EXPIRING_SOON: 'bg-amber-900/70 text-amber-300 border border-amber-700',
  MATURED: 'bg-sky-900/70 text-sky-300 border border-sky-700',
  RENEWED: 'bg-indigo-900/70 text-indigo-300 border border-indigo-700',
  RELEASE_REQUESTED: 'bg-purple-900/70 text-purple-300 border border-purple-700',
  RELEASED: 'bg-teal-900/70 text-teal-200 border border-teal-600',
};

export const InstrumentListPanel: React.FC<Props> = ({
  instruments,
  selectedId,
  canCreate,
  onSelect,
  onCreated,
}) => {
  const [institutionId, setInstitutionId] = useState('INST-001');
  const [fdrRefNo, setFdrRefNo] = useState('');
  const [search, setSearch] = useState('');
  const [stateFilter, setStateFilter] = useState<string>('ALL');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return instruments.filter((i) => {
      const matchesState = stateFilter === 'ALL' || i.lifecycleState === stateFilter;
      const matchesQuery =
        !q ||
        i.fdrRefNo.toLowerCase().includes(q) ||
        i.institutionId.toLowerCase().includes(q) ||
        i.lifecycleState.toLowerCase().includes(q);
      return matchesState && matchesQuery;
    });
  }, [instruments, search, stateFilter]);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!fdrRefNo.trim()) return;
    setError(null);
    setSubmitting(true);
    try {
      const created = await registerInstrument(institutionId.trim(), fdrRefNo.trim());
      setFdrRefNo('');
      onCreated(created);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to register instrument');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 flex flex-col gap-4">
      {canCreate && (
        <>
          <div>
            <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-300">
              1. Register FDR Instrument
            </h2>
            <p className="text-xs text-slate-400 mt-0.5">
              Initializes <code className="text-slate-300">lifecycle_state = UNATTESTED</code>
            </p>
          </div>

          <form onSubmit={handleSubmit} className="grid grid-cols-1 gap-2">
            <input
              type="text"
              value={institutionId}
              onChange={(e) => setInstitutionId(e.target.value)}
              placeholder="Institution ID (e.g. INST-001)"
              className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 focus:border-sky-500 focus:outline-none"
              required
            />
            <input
              type="text"
              value={fdrRefNo}
              onChange={(e) => setFdrRefNo(e.target.value)}
              placeholder="FDR Ref No (e.g. FDR-2026-001)"
              className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 focus:border-sky-500 focus:outline-none"
              required
            />
            <button
              type="submit"
              disabled={submitting}
              className="rounded-lg bg-sky-600 hover:bg-sky-500 disabled:opacity-50 px-3 py-2 text-sm font-medium text-white transition"
            >
              {submitting ? 'Registering...' : 'Register Instrument'}
            </button>
            {error && <p className="text-xs text-rose-400">{error}</p>}
          </form>
        </>
      )}

      <div className={`${canCreate ? 'border-t border-slate-800 pt-3' : ''} space-y-2`}>
        <div className="flex items-center justify-between">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
            Instruments ({filtered.length})
          </h3>
          <select
            value={stateFilter}
            onChange={(e) => setStateFilter(e.target.value)}
            className="rounded border border-slate-800 bg-slate-950 px-2 py-1 text-[11px] text-slate-300"
          >
            <option value="ALL">All States</option>
            <option value="UNATTESTED">UNATTESTED</option>
            <option value="ACTIVE">ACTIVE</option>
            <option value="RELEASE_REQUESTED">RELEASE_REQUESTED</option>
            <option value="RELEASED">RELEASED</option>
          </select>
        </div>
        <input
          type="search"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Filter by ref, institution, or state..."
          className="w-full rounded-lg border border-slate-800 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-200 focus:border-sky-500 focus:outline-none"
        />
        <div className="flex flex-col gap-1.5 max-h-96 overflow-y-auto">
          {filtered.length === 0 && (
            <p className="text-xs text-slate-500 italic">No matching instruments.</p>
          )}
          {filtered.map((inst) => (
            <button
              key={inst.id}
              onClick={() => onSelect(inst.id)}
              className={`text-left rounded-lg border px-3 py-2 transition ${
                selectedId === inst.id
                  ? 'border-sky-500 bg-slate-800/80'
                  : 'border-slate-800 bg-slate-950/60 hover:border-slate-700'
              }`}
            >
              <div className="flex items-center justify-between gap-2">
                <span className="text-sm font-medium text-slate-100 truncate">
                  {inst.fdrRefNo}
                </span>
                <span
                  className={`text-[10px] font-semibold px-2 py-0.5 rounded-full ${
                    STATE_BADGE[inst.lifecycleState] ?? 'bg-slate-700 text-slate-200'
                  }`}
                >
                  {inst.lifecycleState}
                </span>
              </div>
              <div className="text-xs text-slate-400 mt-0.5 flex justify-between">
                <span>{inst.institutionId}</span>
                <span>OCR: {inst.extractionStatus}</span>
              </div>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
};
