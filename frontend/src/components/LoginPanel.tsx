import React, { useState } from 'react';
import {
  acceptInvitation,
  bootstrapActivate,
  bootstrapInit,
  enrollMfa,
  login,
  logout,
  verifyMfa,
} from '../api';
import type { AuthenticatedPrincipal, MfaEnrollOutcome } from '../types';

interface Props {
  preMfaPrincipal: AuthenticatedPrincipal | null;
  onAuthenticated: () => void;
}

type AuthTab = 'LOGIN' | 'BOOTSTRAP' | 'INVITE';

const SEEDED_ACCOUNTS = [
  { label: 'Institution', email: 'institution@fdr.local' },
  { label: 'Reviewer', email: 'reviewer@fdr.local' },
  { label: 'Approver (MFA)', email: 'approver@fdr.local' },
  { label: 'Bank Verifier', email: 'bank@fdr.local' },
  { label: 'Auditor', email: 'auditor@fdr.local' },
  { label: 'Super Admin (MFA)', email: 'admin@fdr.local' },
];

export const LoginPanel: React.FC<Props> = ({
  preMfaPrincipal,
  onAuthenticated,
}) => {
  const [tab, setTab] = useState<AuthTab>('LOGIN');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [mfaCode, setMfaCode] = useState('');
  const [recoveryCode, setRecoveryCode] = useState('');
  const [showAdvancedMfa, setShowAdvancedMfa] = useState(false);

  // Bootstrap state
  const [bsEmail, setBsEmail] = useState('superadmin@fdrledger.local');
  const [bsName, setBsName] = useState('Platform Super Admin');
  const [bsToken, setBsToken] = useState('');
  const [bsPassword, setBsPassword] = useState('');
  const [issuedBootstrapToken, setIssuedBootstrapToken] = useState<string | null>(null);

  // Invite acceptance state
  const [invToken, setInvToken] = useState('');
  const [invName, setInvName] = useState('');
  const [invPassword, setInvPassword] = useState('');

  // MFA enrollment state
  const [mfaData, setMfaData] = useState<MfaEnrollOutcome | null>(null);
  const [enrollTotp, setEnrollTotp] = useState('');

  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const outcome = await login(email.trim(), password, mfaCode.trim(), recoveryCode.trim());
      if (outcome.preMfaSetupOnly) {
        setMsg('Password verified. Complete mandatory TOTP MFA enrollment to activate your session.');
      }
      onAuthenticated();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Login failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleBootstrapInit(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const res = await bootstrapInit(bsEmail.trim(), bsName.trim());
      setIssuedBootstrapToken(res.oneTimeActivationToken);
      setBsToken(res.oneTimeActivationToken);
      setMsg(`Bootstrap initialized for ${res.email}. Complete Step 2 below with the one-time token.`);
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Bootstrap init failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleBootstrapActivate(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const res = await bootstrapActivate(bsToken.trim(), bsPassword);
      setMsg(`Account status: ${res.status}. Sign in on the Login tab to enroll MFA.`);
      setEmail(bsEmail.trim());
      setTab('LOGIN');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Bootstrap activation failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleAcceptInvite(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const res = await acceptInvitation(invToken.trim(), invName.trim(), invPassword);
      setMsg(`Invitation accepted (status: ${res.status}). You can now sign in.`);
      setTab('LOGIN');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Invitation acceptance failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleStartMfaEnroll() {
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      const data = await enrollMfa();
      setMfaData(data);
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'MFA enrollment failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleVerifyMfa(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      await verifyMfa(enrollTotp.trim());
      setMfaData(null);
      onAuthenticated();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'MFA verification failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleLogoutPreMfa() {
    await logout();
    onAuthenticated();
  }

  // Mandatory MFA setup view for PRE_MFA_SETUP sessions
  if (preMfaPrincipal && preMfaPrincipal.preMfaSetupOnly) {
    return (
      <div className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-4">
        <div className="w-full max-w-lg rounded-2xl border border-slate-800 bg-slate-900/90 p-6 shadow-2xl space-y-5">
          <div className="flex items-start justify-between gap-3 border-b border-slate-800 pb-4">
            <div>
              <span className="inline-block rounded-full bg-amber-950/80 border border-amber-700/70 px-2.5 py-0.5 text-[11px] font-semibold text-amber-300">
                PRE_MFA_SETUP
              </span>
              <h1 className="text-lg font-bold text-white mt-2">Mandatory TOTP MFA Setup</h1>
              <p className="text-xs text-slate-400 mt-0.5">
                Signed in as <span className="text-sky-300 font-mono">{preMfaPrincipal.email}</span> (
                {preMfaPrincipal.roles.join(', ')})
              </p>
            </div>
            <button
              type="button"
              onClick={handleLogoutPreMfa}
              className="rounded-lg border border-slate-700 px-3 py-1.5 text-xs text-slate-300 hover:bg-slate-800"
            >
              Sign Out
            </button>
          </div>

          {!mfaData ? (
            <div className="space-y-3">
              <p className="text-xs text-slate-300 leading-relaxed">
                Privileged roles require TOTP multi-factor authentication before accessing FDR governance endpoints.
              </p>
              <button
                type="button"
                disabled={busy}
                onClick={handleStartMfaEnroll}
                className="w-full rounded-lg bg-sky-600 hover:bg-sky-500 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white"
              >
                {busy ? 'Generating...' : 'Generate TOTP Secret & Recovery Codes'}
              </button>
            </div>
          ) : (
            <form onSubmit={handleVerifyMfa} className="space-y-4">
              <div className="rounded-xl border border-slate-800 bg-slate-950 p-3.5 space-y-2 text-xs">
                <div>
                  <span className="text-slate-400">Base32 Secret:</span>{' '}
                  <code className="text-emerald-300 font-mono select-all">{mfaData.base32Secret}</code>
                </div>
                <div className="break-all">
                  <span className="text-slate-400">Provisioning URI:</span>{' '}
                  <code className="text-sky-300 font-mono text-[11px] select-all">{mfaData.provisioningUri}</code>
                </div>
                <div>
                  <span className="text-slate-400">One-Time Recovery Codes:</span>
                  <div className="mt-1 grid grid-cols-2 gap-1 font-mono text-[11px] text-amber-200">
                    {mfaData.recoveryCodes.map((c) => (
                      <div key={c} className="rounded bg-slate-900 px-2 py-1 border border-slate-800">
                        {c}
                      </div>
                    ))}
                  </div>
                </div>
              </div>

              <div>
                <label className="block text-xs text-slate-300 mb-1">Enter 6-Digit TOTP Code</label>
                <input
                  value={enrollTotp}
                  onChange={(e) => setEnrollTotp(e.target.value)}
                  placeholder="123456"
                  required
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm font-mono tracking-widest text-white"
                />
              </div>

              <button
                type="submit"
                disabled={busy}
                className="w-full rounded-lg bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white"
              >
                {busy ? 'Verifying...' : 'Verify & Activate Session'}
              </button>
            </form>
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
  }

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center p-4">
      <div className="w-full max-w-md space-y-5">
        <div className="text-center space-y-1.5">
          <div className="inline-flex items-center gap-2 rounded-full border border-sky-800/70 bg-sky-950/50 px-3 py-1 text-[11px] font-medium text-sky-300">
            SIH26265 • Claim-Split Governance
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-white">Claim-Split FDR Ledger</h1>
          <p className="text-xs text-slate-400">
            Session-authenticated institutional FDR governance, bank attestation &amp; hash-chained audit ledger
          </p>
        </div>

        <div className="rounded-2xl border border-slate-800 bg-slate-900/80 shadow-2xl overflow-hidden">
          <div className="grid grid-cols-3 border-b border-slate-800 text-xs font-medium">
            {(['LOGIN', 'BOOTSTRAP', 'INVITE'] as AuthTab[]).map((t) => (
              <button
                key={t}
                type="button"
                onClick={() => {
                  setTab(t);
                  setErr(null);
                  setMsg(null);
                }}
                className={`py-3 transition ${
                  tab === t
                    ? 'bg-slate-800/80 text-sky-300 border-b-2 border-sky-400'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                {t === 'LOGIN' ? 'Sign In' : t === 'BOOTSTRAP' ? 'Bootstrap' : 'Accept Invite'}
              </button>
            ))}
          </div>

          <div className="p-6 space-y-4">
            {tab === 'LOGIN' && (
              <form onSubmit={handleLogin} className="space-y-3.5">
                <div>
                  <label className="block text-xs text-slate-400 mb-1">Email Address</label>
                  <input
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="user@institution.local"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-sky-500 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-xs text-slate-400 mb-1">Password</label>
                  <input
                    type="password"
                    required
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••••••"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-sky-500 focus:outline-none"
                  />
                </div>

                <div>
                  <button
                    type="button"
                    onClick={() => setShowAdvancedMfa((v) => !v)}
                    className="text-[11px] text-sky-400 hover:underline"
                  >
                    {showAdvancedMfa ? 'Hide MFA / Recovery Code' : 'Have TOTP MFA or Recovery Code?'}
                  </button>
                  {showAdvancedMfa && (
                    <div className="mt-2 grid grid-cols-2 gap-2">
                      <input
                        value={mfaCode}
                        onChange={(e) => setMfaCode(e.target.value)}
                        placeholder="6-digit TOTP"
                        className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs font-mono text-white"
                      />
                      <input
                        value={recoveryCode}
                        onChange={(e) => setRecoveryCode(e.target.value)}
                        placeholder="Recovery code"
                        className="rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1.5 text-xs font-mono text-white"
                      />
                    </div>
                  )}
                </div>

                <button
                  type="submit"
                  disabled={busy}
                  className="w-full rounded-lg bg-sky-600 hover:bg-sky-500 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white transition"
                >
                  {busy ? 'Signing in...' : 'Sign In'}
                </button>
                <div className="border-t border-slate-800 pt-3 space-y-2">
                  <div className="text-[11px] text-slate-400">
                    Quick-fill MySQL seeded RBAC account (<code className="text-slate-300">FdrLedger@2026</code>):
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {SEEDED_ACCOUNTS.map((acc) => (
                      <button
                        key={acc.email}
                        type="button"
                        onClick={() => {
                          setEmail(acc.email);
                          setPassword('FdrLedger@2026');
                        }}
                        className="rounded-md border border-slate-700 bg-slate-950 hover:border-sky-500 px-2 py-1 text-[11px] text-slate-200 transition"
                      >
                        {acc.label}
                      </button>
                    ))}
                  </div>
                </div>
              </form>
            )}

            {tab === 'BOOTSTRAP' && (
              <div className="space-y-4">
                <form onSubmit={handleBootstrapInit} className="space-y-2.5">
                  <div className="text-xs font-semibold text-slate-300">Step 1: Initialize SUPER_ADMIN</div>
                  <input
                    type="email"
                    required
                    value={bsEmail}
                    onChange={(e) => setBsEmail(e.target.value)}
                    placeholder="superadmin@fdrledger.local"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                  />
                  <input
                    required
                    value={bsName}
                    onChange={(e) => setBsName(e.target.value)}
                    placeholder="Full Name"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg bg-indigo-600 hover:bg-indigo-500 disabled:opacity-50 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Initialize Bootstrap (Requires BOOTSTRAP_ENABLED=true)
                  </button>
                </form>

                {issuedBootstrapToken && (
                  <div className="rounded-lg border border-amber-700/60 bg-amber-950/40 p-2.5 text-[11px] text-amber-200 break-all">
                    One-Time Token: <code className="font-mono select-all">{issuedBootstrapToken}</code>
                  </div>
                )}

                <form onSubmit={handleBootstrapActivate} className="space-y-2.5 border-t border-slate-800 pt-3">
                  <div className="text-xs font-semibold text-slate-300">Step 2: Activate with Token</div>
                  <input
                    required
                    value={bsToken}
                    onChange={(e) => setBsToken(e.target.value)}
                    placeholder="Activation Token"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs font-mono text-white"
                  />
                  <input
                    type="password"
                    required
                    value={bsPassword}
                    onChange={(e) => setBsPassword(e.target.value)}
                    placeholder="Strong Password (12+ chars)"
                    className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Set Password &amp; Activate
                  </button>
                </form>
              </div>
            )}

            {tab === 'INVITE' && (
              <form onSubmit={handleAcceptInvite} className="space-y-3">
                <input
                  required
                  value={invToken}
                  onChange={(e) => setInvToken(e.target.value)}
                  placeholder="Invitation Token"
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs font-mono text-white"
                />
                <input
                  required
                  value={invName}
                  onChange={(e) => setInvName(e.target.value)}
                  placeholder="Full Name"
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                />
                <input
                  type="password"
                  required
                  value={invPassword}
                  onChange={(e) => setInvPassword(e.target.value)}
                  placeholder="Strong Password (12+ chars)"
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
                />
                <button
                  type="submit"
                  disabled={busy}
                  className="w-full rounded-lg bg-sky-600 hover:bg-sky-500 disabled:opacity-50 px-3 py-2 text-xs font-semibold text-white"
                >
                  Accept Invitation
                </button>
                <div className="border-t border-slate-800 pt-3 space-y-2">
                  <div className="text-[11px] text-slate-400">
                    Quick-fill MySQL seeded RBAC account (<code className="text-slate-300">FdrLedger@2026</code>):
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {SEEDED_ACCOUNTS.map((acc) => (
                      <button
                        key={acc.email}
                        type="button"
                        onClick={() => {
                          setEmail(acc.email);
                          setPassword('FdrLedger@2026');
                        }}
                        className="rounded-md border border-slate-700 bg-slate-950 hover:border-sky-500 px-2 py-1 text-[11px] text-slate-200 transition"
                      >
                        {acc.label}
                      </button>
                    ))}
                  </div>
                </div>
              </form>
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
      </div>
    </div>
  );
};
