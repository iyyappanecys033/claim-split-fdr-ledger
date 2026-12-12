import React, { useCallback, useEffect, useState } from 'react';
import {
  createInvitation,
  listBankVerifiers,
  provisionBankVerifier,
  revokeBankVerifier,
  rotateBankVerifier,
} from '../api';
import type { BankVerifierView } from '../types';

export const AdminGovernancePanel: React.FC = () => {
  const [verifiers, setVerifiers] = useState<BankVerifierView[]>([]);
  const [bankCode, setBankCode] = useState('HDFC');
  const [keyId, setKeyId] = useState(`hdfc-key-${Date.now().toString().slice(-4)}`);
  const [oneTimeSecret, setOneTimeSecret] = useState<string | null>(null);

  // Invite form
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteRole, setInviteRole] = useState('INSTITUTION_USER');
  const [inviteInstId, setInviteInstId] = useState('');
  const [issuedInviteToken, setIssuedInviteToken] = useState<string | null>(null);

  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  const loadVerifiers = useCallback(async () => {
    try {
      const list = await listBankVerifiers();
      setVerifiers(list);
    } catch {
      // user may not have SYSTEM_CONFIG_MANAGE / AUDIT_READ
    }
  }, []);

  useEffect(() => {
    loadVerifiers();
  }, [loadVerifiers]);

  async function handleProvision(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setOneTimeSecret(null);
    try {
      const res = await provisionBankVerifier(bankCode.trim(), keyId.trim());
      setOneTimeSecret(res.oneTimeHmacSecret);
      setMsg(`Provisioned ${res.bankCode} key '${res.keyId}'. Save the one-time secret below.`);
      setKeyId(`${bankCode.trim().toLowerCase()}-key-${Date.now().toString().slice(-4)}`);
      loadVerifiers();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Provisioning failed');
    }
  }

  async function handleRotate(existingKeyId: string) {
    setErr(null);
    setMsg(null);
    setOneTimeSecret(null);
    const newKeyId = `${existingKeyId}-r${Date.now().toString().slice(-3)}`;
    try {
      const res = await rotateBankVerifier(existingKeyId, newKeyId, 24);
      setOneTimeSecret(res.oneTimeHmacSecret);
      setMsg(`Rotated '${existingKeyId}' -> '${res.keyId}' (24h overlap).`);
      loadVerifiers();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Rotation failed');
    }
  }

  async function handleRevoke(existingKeyId: string) {
    setErr(null);
    setMsg(null);
    try {
      await revokeBankVerifier(existingKeyId);
      setMsg(`Revoked key '${existingKeyId}'.`);
      loadVerifiers();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Revocation failed');
    }
  }

  async function handleInvite(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setIssuedInviteToken(null);
    try {
      const instId = inviteInstId.trim() ? Number(inviteInstId.trim()) : null;
      const res = await createInvitation(inviteEmail.trim(), instId, inviteRole);
      setIssuedInviteToken(res.invitationToken);
      setMsg(`Invitation created for ${inviteEmail.trim()} (${inviteRole}).`);
      setInviteEmail('');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Invitation creation failed');
    }
  }

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 space-y-4">
        <div>
          <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-200">
            Bank Verifier Keys (AES-256-GCM)
          </h2>
          <p className="text-xs text-slate-400 mt-0.5">
            Provision, rotate, and revoke per-bank HMAC-SHA256 keys (requires <code>SYSTEM_CONFIG_MANAGE</code>).
          </p>
        </div>

        <form onSubmit={handleProvision} className="grid grid-cols-1 sm:grid-cols-3 gap-2">
          <input
            value={bankCode}
            onChange={(e) => setBankCode(e.target.value)}
            placeholder="Bank Code (e.g. HDFC)"
            required
            className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
          />
          <input
            value={keyId}
            onChange={(e) => setKeyId(e.target.value)}
            placeholder="Key ID"
            required
            className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs font-mono text-white"
          />
          <button
            type="submit"
            className="rounded-lg bg-sky-600 hover:bg-sky-500 px-3 py-2 text-xs font-semibold text-white"
          >
            Provision Key
          </button>
        </form>

        {oneTimeSecret && (
          <div className="rounded-lg border border-amber-700 bg-amber-950/50 p-3 text-xs text-amber-200 break-all">
            <div className="font-semibold mb-1">One-Time HMAC Secret (shown once):</div>
            <code className="font-mono select-all">{oneTimeSecret}</code>
          </div>
        )}

        <div className="space-y-2 max-h-72 overflow-y-auto">
          {verifiers.length === 0 ? (
            <div className="text-xs text-slate-500">No bank verifier keys found (or insufficient permissions).</div>
          ) : (
            verifiers.map((v) => (
              <div
                key={v.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-800 bg-slate-950/80 px-3 py-2 text-xs"
              >
                <div>
                  <span className="font-mono font-semibold text-white">{v.keyId}</span>{' '}
                  <span className="text-slate-400">({v.bankCode})</span>
                  <span
                    className={`ml-2 rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                      v.status === 'ACTIVE'
                        ? 'bg-emerald-950 text-emerald-300 border border-emerald-700'
                        : v.status === 'ROTATING'
                          ? 'bg-amber-950 text-amber-300 border border-amber-700'
                          : 'bg-rose-950 text-rose-300 border border-rose-700'
                    }`}
                  >
                    {v.status}
                  </span>
                </div>
                {v.status !== 'REVOKED' && (
                  <div className="flex gap-1.5">
                    <button
                      type="button"
                      onClick={() => handleRotate(v.keyId)}
                      className="rounded border border-amber-700/70 px-2 py-1 text-[11px] text-amber-300 hover:bg-amber-950/60"
                    >
                      Rotate
                    </button>
                    <button
                      type="button"
                      onClick={() => handleRevoke(v.keyId)}
                      className="rounded border border-rose-700/70 px-2 py-1 text-[11px] text-rose-300 hover:bg-rose-950/60"
                    >
                      Revoke
                    </button>
                  </div>
                )}
              </div>
            ))
          )}
        </div>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 space-y-4">
        <div>
          <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-200">
            Invite Governance Actors
          </h2>
          <p className="text-xs text-slate-400 mt-0.5">
            Create single-use invitation tokens for institution operators, reviewers, approvers, or bank verifiers.
          </p>
        </div>

        <form onSubmit={handleInvite} className="space-y-2.5">
          <input
            type="email"
            required
            value={inviteEmail}
            onChange={(e) => setInviteEmail(e.target.value)}
            placeholder="actor@example.local"
            className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
          />
          <div className="grid grid-cols-2 gap-2">
            <select
              value={inviteRole}
              onChange={(e) => setInviteRole(e.target.value)}
              className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            >
              <option value="INSTITUTION_USER">INSTITUTION_USER</option>
              <option value="INSTITUTION_ADMIN">INSTITUTION_ADMIN</option>
              <option value="BANK_VERIFIER">BANK_VERIFIER</option>
              <option value="REGULATOR_REVIEWER">REGULATOR_REVIEWER</option>
              <option value="REGULATOR_APPROVER">REGULATOR_APPROVER</option>
              <option value="AUDITOR">AUDITOR</option>
              <option value="SECURITY_ADMIN">SECURITY_ADMIN</option>
            </select>
            <input
              value={inviteInstId}
              onChange={(e) => setInviteInstId(e.target.value)}
              placeholder="Institution PK ID (optional)"
              className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
          </div>
          <button
            type="submit"
            className="w-full rounded-lg bg-emerald-600 hover:bg-emerald-500 px-3 py-2 text-xs font-semibold text-white"
          >
            Generate Invitation Token
          </button>
        </form>

        {issuedInviteToken && (
          <div className="rounded-lg border border-sky-700 bg-sky-950/50 p-3 text-xs text-sky-200 break-all">
            <div className="font-semibold mb-1">One-Time Invitation Token:</div>
            <code className="font-mono select-all">{issuedInviteToken}</code>
          </div>
        )}

        {err && (
          <div className="rounded-lg border border-rose-800 bg-rose-950/60 px-3 py-2 text-xs text-rose-200">
            {err}
          </div>
        )}
        {msg && (
          <div className="rounded-lg border border-emerald-800 bg-emerald-950/50 px-3 py-2 text-xs text-emerald-200">
            {msg}
          </div>
        )}
      </div>
    </div>
  );
};
