import { useCallback, useEffect, useState } from 'react';
import {
  getInstrumentDetail,
  getMe,
  listInstruments,
  logout,
  selectActiveInstitution,
} from './api';
import type { RequestAuthContext } from './api';
import { AdminGovernancePanel } from './components/AdminGovernancePanel';
import { InstrumentDetailPanel } from './components/InstrumentDetailPanel';
import { InstrumentListPanel } from './components/InstrumentListPanel';
import { LedgerFaultPanel } from './components/LedgerFaultPanel';
import { LoginPanel } from './components/LoginPanel';
import type {
  AuthenticatedPrincipal,
  DemoRole,
  InstrumentDetail,
  InstrumentSummary,
} from './types';

type WorkspaceTab = 'INSTRUMENTS' | 'ADMIN' | 'LEDGER';

export default function App() {
  const [principal, setPrincipal] = useState<AuthenticatedPrincipal | null>(null);
  const [authChecked, setAuthChecked] = useState(false);
  const [demoMode, setDemoMode] = useState(false);
  const [demoRole, setDemoRole] = useState<DemoRole>('INSTITUTION_USER');

  const [tab, setTab] = useState<WorkspaceTab>('INSTRUMENTS');
  const [instruments, setInstruments] = useState<InstrumentSummary[]>([]);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detail, setDetail] = useState<InstrumentDetail | null>(null);
  const [activeInstInput, setActiveInstInput] = useState('');
  const [instStatusMsg, setInstStatusMsg] = useState<string | null>(null);

  const authCtx: RequestAuthContext = demoMode ? { demoMode: true, demoRole } : {};

  const checkSession = useCallback(async () => {
    try {
      const me = await getMe();
      setPrincipal(me);
    } catch {
      setPrincipal(null);
    } finally {
      setAuthChecked(true);
    }
  }, []);

  useEffect(() => {
    checkSession();
  }, [checkSession]);

  const isWorkspaceReady = demoMode || (principal !== null && !principal.preMfaSetupOnly);

  const loadList = useCallback(async () => {
    if (!isWorkspaceReady) return;
    try {
      const data = await listInstruments(authCtx);
      setInstruments(data);
    } catch {
      setInstruments([]);
    }
  }, [isWorkspaceReady, demoMode, demoRole]);

  const loadDetail = useCallback(
    async (id: number | null) => {
      if (!isWorkspaceReady || id === null) {
        setDetail(null);
        return;
      }
      try {
        const d = await getInstrumentDetail(id, authCtx);
        setDetail(d);
      } catch {
        setDetail(null);
      }
    },
    [isWorkspaceReady, demoMode, demoRole],
  );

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

  async function handleLogout() {
    try {
      await logout();
    } catch {
      // ignore
    }
    setPrincipal(null);
    setDemoMode(false);
    setInstruments([]);
    setDetail(null);
    setSelectedId(null);
  }

  async function handleSwitchInstitution(e: React.FormEvent) {
    e.preventDefault();
    if (!activeInstInput.trim()) return;
    try {
      const res = await selectActiveInstitution(Number(activeInstInput.trim()));
      setInstStatusMsg(`Active institution #${res.activeInstitutionId}`);
      refreshAll();
    } catch (ex) {
      setInstStatusMsg(ex instanceof Error ? ex.message : 'Switch failed');
    }
  }

  if (!authChecked) {
    return (
      <div className="min-h-screen bg-slate-950 text-slate-300 flex items-center justify-center text-sm">
        Checking session...
      </div>
    );
  }

  if (!isWorkspaceReady) {
    return (
      <LoginPanel
        preMfaPrincipal={principal}
        onAuthenticated={checkSession}
        onEnterDemoMode={() => setDemoMode(true)}
      />
    );
  }

  const isAdmin =
    !demoMode &&
    principal?.roles.some((r) =>
      ['SUPER_ADMIN', 'SECURITY_ADMIN', 'INSTITUTION_ADMIN'].includes(r),
    );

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

        <div className="flex flex-wrap items-center gap-3">
          {demoMode ? (
            <div className="flex items-center gap-2">
              <span className="rounded-full bg-amber-950 border border-amber-700 px-2.5 py-0.5 text-[11px] font-semibold text-amber-300">
                DEMO MODE
              </span>
              <select
                id="role-select"
                value={demoRole}
                onChange={(e) => setDemoRole(e.target.value as DemoRole)}
                className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-100"
              >
                <option value="INSTITUTION_USER">INSTITUTION_USER</option>
                <option value="REGULATOR_APPROVER">REGULATOR_APPROVER</option>
                <option value="AUDITOR">AUDITOR</option>
              </select>
              <button
                type="button"
                onClick={() => setDemoMode(false)}
                className="rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-200 hover:bg-slate-800"
              >
                Exit Demo / Sign In
              </button>
            </div>
          ) : (
            <div className="flex flex-wrap items-center gap-2.5">
              <div className="text-right">
                <div className="text-xs font-medium text-white">{principal?.email}</div>
                <div className="text-[11px] text-sky-400 font-mono">
                  {principal?.roles.join(' • ')}
                </div>
              </div>
              <form onSubmit={handleSwitchInstitution} className="flex items-center gap-1">
                <input
                  value={activeInstInput}
                  onChange={(e) => setActiveInstInput(e.target.value)}
                  placeholder="Inst ID"
                  className="w-20 rounded-lg border border-slate-700 bg-slate-900 px-2 py-1 text-xs text-slate-200"
                />
                <button
                  type="submit"
                  className="rounded-lg border border-slate-700 px-2 py-1 text-xs text-slate-300 hover:bg-slate-800"
                >
                  Switch
                </button>
              </form>
              {instStatusMsg && <span className="text-[11px] text-emerald-400">{instStatusMsg}</span>}
              <button
                type="button"
                onClick={handleLogout}
                className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-800"
              >
                Sign Out
              </button>
            </div>
          )}
        </div>
      </header>

      <nav className="max-w-7xl mx-auto mb-5 flex flex-wrap gap-2">
        <button
          type="button"
          onClick={() => setTab('INSTRUMENTS')}
          className={`rounded-lg px-4 py-2 text-xs font-semibold transition ${
            tab === 'INSTRUMENTS'
              ? 'bg-sky-600 text-white'
              : 'bg-slate-900 text-slate-300 border border-slate-800 hover:bg-slate-800'
          }`}
        >
          Instruments &amp; 3-Person Governance
        </button>
        {isAdmin && (
          <button
            type="button"
            onClick={() => setTab('ADMIN')}
            className={`rounded-lg px-4 py-2 text-xs font-semibold transition ${
              tab === 'ADMIN'
                ? 'bg-sky-600 text-white'
                : 'bg-slate-900 text-slate-300 border border-slate-800 hover:bg-slate-800'
            }`}
          >
            Bank Verifiers &amp; Invitations
          </button>
        )}
        <button
          type="button"
          onClick={() => setTab('LEDGER')}
          className={`rounded-lg px-4 py-2 text-xs font-semibold transition ${
            tab === 'LEDGER'
              ? 'bg-sky-600 text-white'
              : 'bg-slate-900 text-slate-300 border border-slate-800 hover:bg-slate-800'
          }`}
        >
          Attestation Simulator &amp; Decision Ledger
        </button>
      </nav>

      {tab === 'INSTRUMENTS' && (
        <main className="max-w-7xl mx-auto grid grid-cols-1 lg:grid-cols-12 gap-5">
          <div className="lg:col-span-4">
            <InstrumentListPanel
              instruments={instruments}
              selectedId={selectedId}
              authCtx={authCtx}
              onSelect={(id) => setSelectedId(id)}
              onCreated={(created) => {
                setSelectedId(created.id);
                loadList();
              }}
            />
          </div>
          <div className="lg:col-span-8">
            <InstrumentDetailPanel
              detail={detail}
              authCtx={authCtx}
              userRoles={principal?.roles ?? []}
              onRefresh={refreshAll}
            />
          </div>
        </main>
      )}

      {tab === 'ADMIN' && isAdmin && (
        <main className="max-w-7xl mx-auto">
          <AdminGovernancePanel />
        </main>
      )}

      {tab === 'LEDGER' && (
        <main className="max-w-7xl mx-auto">
          <LedgerFaultPanel
            selectedInstrumentId={selectedId}
            authCtx={authCtx}
            onAfterAttestation={refreshAll}
          />
        </main>
      )}
    </div>
  );
}
