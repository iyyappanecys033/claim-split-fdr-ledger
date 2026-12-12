import React, { useState } from 'react';
import {
  canonicalAttestationJson,
  hmacSha256Hex,
  listLedger,
  sendAttestation,
  verifyLedger,
} from '../api';
import type { RequestAuthContext } from '../api';
import type { AttestationPayload, LedgerEntry, LedgerVerifyResult } from '../types';

interface Props {
  selectedInstrumentId: number | null;
  authCtx: RequestAuthContext;
  onAfterAttestation: () => void;
}

const DEFAULT_SECRET = 'dev-attestation-hmac-secret-change-in-prod';
const DEMO_MODE = import.meta.env.VITE_DEMO_MODE === 'true';

export const LedgerFaultPanel: React.FC<Props> = ({
  selectedInstrumentId,
  authCtx,
  onAfterAttestation,
}) => {
  const [bankKeyId, setBankKeyId] = useState('');
  const [secret, setSecret] = useState(DEFAULT_SECRET);
  const [bankCode, setBankCode] = useState('HDFC');
  const [amountPaise, setAmountPaise] = useState('5000000');
  const [maturityDate, setMaturityDate] = useState('2027-06-10');
  const [lastIdemKey, setLastIdemKey] = useState<string | null>(null);
  const [lastAsOfTs, setLastAsOfTs] = useState<string | null>(null);
  const [verifyResult, setVerifyResult] = useState<LedgerVerifyResult | null>(null);
  const [entries, setEntries] = useState<LedgerEntry[]>([]);
  const [logMsg, setLogMsg] = useState<string | null>(null);
  const [errMsg, setErrMsg] = useState<string | null>(null);

  async function dispatchAttestation(mode: 'VALID' | 'DUPLICATE_KEY' | 'STALE_TS' | 'BAD_HMAC') {
    if (!selectedInstrumentId) {
      setErrMsg('Select an instrument first.');
      return;
    }
    setErrMsg(null);
    setLogMsg(null);

    const nowIso = new Date().toISOString();
    const asOfTs =
      mode === 'STALE_TS' && lastAsOfTs
        ? new Date(new Date(lastAsOfTs).getTime() - 60_000).toISOString()
        : mode === 'STALE_TS'
          ? '2020-01-01T00:00:00Z'
          : nowIso;

    const idemKey =
      mode === 'DUPLICATE_KEY' && lastIdemKey
        ? lastIdemKey
        : `idem-${selectedInstrumentId}-${Date.now()}`;

    const payload: AttestationPayload = {
      instrumentId: selectedInstrumentId,
      asOfTs,
      bankCode,
      amountPaise: Number(amountPaise),
      issueDate: '2026-01-10',
      maturityDate,
      attestedStatus: 'ACTIVE',
    };

    const canonical = canonicalAttestationJson(payload);
    let sig = await hmacSha256Hex(secret, canonical);
    if (mode === 'BAD_HMAC') {
      sig = (sig[0] === 'a' ? 'b' : 'a') + sig.slice(1);
    }

    try {
      const res = await sendAttestation(payload, sig, idemKey, bankKeyId);
      if (mode === 'VALID') {
        setLastIdemKey(idemKey);
        setLastAsOfTs(asOfTs);
      }
      setLogMsg(`${mode} succeeded: ${JSON.stringify(res)}`);
      onAfterAttestation();
      await refreshLedger();
    } catch (err) {
      setErrMsg(`${mode} rejected -> ${err instanceof Error ? err.message : String(err)}`);
      await refreshLedger();
    }
  }

  async function refreshLedger() {
    try {
      const [verify, rows] = await Promise.all([verifyLedger(authCtx), listLedger(authCtx)]);
      setVerifyResult(verify);
      setEntries(rows);
    } catch (err) {
      setErrMsg(err instanceof Error ? err.message : 'Failed to load ledger');
    }
  }

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 flex flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-300">
            3. Decision Ledger {DEMO_MODE ? '& Fault-Injection Panel' : 'Verification'}
          </h2>
          <p className="text-xs text-slate-400">
            {DEMO_MODE
              ? 'Test HMAC verification, idempotency, monotonic as_of_ts, and hash-chain integrity.'
              : 'Verify tamper-evident SHA-256 hash chain integrity (fault injection hidden in production mode).'}
          </p>
        </div>
        <button
          type="button"
          onClick={refreshLedger}
          className="rounded-lg bg-emerald-600 hover:bg-emerald-500 px-3 py-1.5 text-xs font-semibold text-white"
        >
          Verify Chain
        </button>
      </div>

      {(DEMO_MODE || authCtx.demoMode) && (
        <>
          <div className="grid grid-cols-2 md:grid-cols-5 gap-2">
            <input
              value={bankKeyId}
              onChange={(e) => setBankKeyId(e.target.value)}
              placeholder="X-Bank-Key-Id (optional)"
              className="rounded border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs font-mono text-slate-100"
            />
            <input
              value={bankCode}
              onChange={(e) => setBankCode(e.target.value)}
              placeholder="Bank Code"
              className="rounded border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-100"
            />
            <input
              type="number"
              value={amountPaise}
              onChange={(e) => setAmountPaise(e.target.value)}
              placeholder="Amount (paise)"
              className="rounded border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-100"
            />
            <input
              type="date"
              value={maturityDate}
              onChange={(e) => setMaturityDate(e.target.value)}
              className="rounded border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-100"
            />
            <input
              value={secret}
              onChange={(e) => setSecret(e.target.value)}
              placeholder="HMAC Secret"
              className="rounded border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs text-slate-100"
            />
          </div>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={() => dispatchAttestation('VALID')}
              className="rounded bg-sky-600 hover:bg-sky-500 px-3 py-1.5 text-xs font-medium text-white"
            >
              Send Signed Attestation
            </button>
            <button
              type="button"
              onClick={() => dispatchAttestation('DUPLICATE_KEY')}
              className="rounded bg-slate-700 hover:bg-slate-600 px-3 py-1.5 text-xs font-medium text-white"
            >
              Replay Duplicate Idempotency-Key
            </button>
            <button
              type="button"
              onClick={() => dispatchAttestation('STALE_TS')}
              className="rounded bg-amber-700 hover:bg-amber-600 px-3 py-1.5 text-xs font-medium text-white"
            >
              Inject Stale as_of_ts (409)
            </button>
            <button
              type="button"
              onClick={() => dispatchAttestation('BAD_HMAC')}
              className="rounded bg-rose-700 hover:bg-rose-600 px-3 py-1.5 text-xs font-medium text-white"
            >
              Tamper Signature (401)
            </button>
          </div>
        </>
      )}

      {logMsg && <p className="text-xs text-emerald-400 break-all">{logMsg}</p>}
      {errMsg && <p className="text-xs text-rose-400 break-all">{errMsg}</p>}

      {verifyResult && (
        <div
          className={`rounded-lg border px-3 py-2 text-xs ${
            verifyResult.valid
              ? 'border-emerald-700 bg-emerald-950/60 text-emerald-300'
              : 'border-rose-700 bg-rose-950/60 text-rose-300'
          }`}
        >
          Chain Valid: <strong>{String(verifyResult.valid)}</strong> • Checked Rows:{' '}
          <strong>{verifyResult.checkedCount}</strong> • First Broken ID:{' '}
          <strong>{verifyResult.firstBrokenId ?? 'None'}</strong>
        </div>
      )}

      {entries.length > 0 && (
        <div className="max-h-56 overflow-y-auto border border-slate-800 rounded-lg">
          <table className="w-full text-xs">
            <thead className="bg-slate-950 text-slate-400">
              <tr>
                <th className="text-left px-2.5 py-1.5">ID</th>
                <th className="text-left px-2.5 py-1.5">Instrument</th>
                <th className="text-left px-2.5 py-1.5">Event</th>
                <th className="text-left px-2.5 py-1.5">Entry Hash</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800 bg-slate-950/40">
              {entries.map((row) => (
                <tr key={row.id}>
                  <td className="px-2.5 py-1.5 font-mono">{row.id}</td>
                  <td className="px-2.5 py-1.5 font-mono">#{row.instrumentId}</td>
                  <td className="px-2.5 py-1.5 text-sky-300">{row.eventType}</td>
                  <td className="px-2.5 py-1.5 font-mono text-slate-400 truncate max-w-xs">
                    {row.entryHash}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};
