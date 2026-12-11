import { useCallback, useEffect, useState } from 'react';
import { getInstrumentDetail, listInstruments } from './api';
import { InstrumentDetailPanel } from './components/InstrumentDetailPanel';
import { InstrumentListPanel } from './components/InstrumentListPanel';
import { LedgerFaultPanel } from './components/LedgerFaultPanel';
import type { DemoRole, InstrumentDetail, InstrumentSummary } from './types';

export default function App() {
  const [role, setRole] = useState<DemoRole>('INSTITUTION_USER');
  const [instruments, setInstruments] = useState<InstrumentSummary[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<InstrumentDetail | null>(null);

  const loadList = useCallback(async () => {
    try {
      const data = await listInstruments();
      setInstruments(data);
    } catch {
      // backend may still be starting
    }
  }, []);

  const loadDetail = useCallback(async (id: number | null) => {
    if (id === null) {
      setDetail(null);
      return;
    }
    try {
      const d = await getInstrumentDetail(id);
      setDetail(d);
    } catch {
      setDetail(null);
    }
  }, []);

  useEffect(() => {
    loadList();
  }, [loadList]);

  useEffect(() => {
    loadDetail(selectedId);
  }, [selectedId, loadDetail]);

  const refreshAll = useCallback(() => {
    loadList();
    loadDetail(selectedId);
  }, [loadList, loadDetail, selectedId]);

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 p-4 md:p-6">
      <header className="max-w-7xl mx-auto mb-6 flex flex-wrap items-center justify-between gap-4 border-b border-slate-800 pb-4">
        <div>
          <h1 className="text-xl font-bold tracking-tight text-white">
            Claim-Split FDR Ledger <span className="text-sky-400 text-sm font-mono">(SIH26265)</span>
          </h1>
          <p className="text-xs text-slate-400">
            Hard trust boundary between institution claims / OCR drafts and signed bank attestations
          </p>
        </div>

        <div className="flex items-center gap-2">
          <label className="text-xs text-slate-400" htmlFor="role-select">
            Demo Role:
          </label>
          <select
            id="role-select"
            value={role}
            onChange={(e) => setRole(e.target.value as DemoRole)}
            className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-100"
          >
            <option value="INSTITUTION_USER">INSTITUTION_USER</option>
            <option value="REGULATOR_APPROVER">REGULATOR_APPROVER</option>
            <option value="AUDITOR">AUDITOR</option>
          </select>
        </div>
      </header>

      <main className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-12 gap-5">
        <div className="lg:col-span-4">
          <InstrumentListPanel
            instruments={instruments}
            selectedId={selectedId}
            role={role}
            onSelect={(id) => setSelectedId(id)}
            onCreated={(created) => {
              setSelectedId(created.id);
              loadList();
            }}
          />
        </div>
        <div className="lg:col-span-8 flex flex-col gap-5">
          <InstrumentDetailPanel detail={detail} role={role} onRefresh={refreshAll} />
          <LedgerFaultPanel selectedInstrumentId={selectedId} onAfterAttestation={refreshAll} />
        </div>
      </main>
    </div>
  );
}
