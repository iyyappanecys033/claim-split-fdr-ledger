import React, { useState } from 'react';
import {
  acceptInvitation,
  bootstrapActivate,
  bootstrapInit,
  confirmPasswordReset,
  enrollMfa,
  login,
  logout,
  requestPasswordReset,
  verifyMfa,
} from '../api';
import type { AuthenticatedPrincipal, MfaEnrollOutcome } from '../types';
import { AlertBanner, StatusBadge } from './ui/DesignSystem';
import { ShieldCheckIcon } from './ui/Icons';

interface Props {
  preMfaPrincipal: AuthenticatedPrincipal | null;
  onAuthenticated: () => void;
}

type AuthTab = 'LOGIN' | 'INVITE' | 'RESET' | 'BOOTSTRAP';

export const LoginPanel: React.FC<Props> = ({ preMfaPrincipal, onAuthenticated }) => {
  const [tab, setTab] = useState<AuthTab>('LOGIN');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [mfaCode, setMfaCode] = useState('');
  const [recoveryCode, setRecoveryCode] = useState('');
  const [showMfaInputs, setShowMfaInputs] = useState(false);

  // Bootstrap state
  const [bsEmail, setBsEmail] = useState('');
  const [bsName, setBsName] = useState('');
  const [bsToken, setBsToken] = useState('');
  const [bsPassword, setBsPassword] = useState('');
  const [issuedBootstrapToken, setIssuedBootstrapToken] = useState<string | null>(null);

  // Invite acceptance state
  const [invToken, setInvToken] = useState('');
  const [invName, setInvName] = useState('');
  const [invPassword, setInvPassword] = useState('');

  // Password reset state
  const [resetEmail, setResetEmail] = useState('');
  const [resetToken, setResetToken] = useState('');
  const [resetNewPass, setResetNewPass] = useState('');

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
        setMsg('Credentials verified. Complete mandatory TOTP MFA enrollment to activate your session.');
      }
      onAuthenticated();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Authentication failed');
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
      setMsg(`Bootstrap initialized for ${res.email}. Activate your account in Step 2 below.`);
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Bootstrap initialization failed');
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
      setMsg(`Account status: ${res.status}. Sign in to complete TOTP MFA enrollment.`);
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
      setMsg(`Invitation accepted (status: ${res.status}). Sign in to continue.`);
      setTab('LOGIN');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Invitation acceptance failed');
    } finally {
      setBusy(false);
    }
  }

  async function handlePasswordResetReq(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      await requestPasswordReset(resetEmail.trim());
      setMsg('If the account exists, a password reset token has been issued.');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Password reset request failed');
    } finally {
      setBusy(false);
    }
  }

  async function handlePasswordResetConfirm(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setBusy(true);
    try {
      await confirmPasswordReset(resetToken.trim(), resetNewPass);
      setMsg('Password updated and active sessions revoked. You may now sign in.');
      setTab('LOGIN');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Password reset confirmation failed');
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
      setErr(ex instanceof Error ? ex.message : 'MFA enrollment initialization failed');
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
      setErr(ex instanceof Error ? ex.message : 'TOTP verification failed');
    } finally {
      setBusy(false);
    }
  }

  async function handleLogoutPreMfa() {
    await logout();
    onAuthenticated();
  }

  // Mandatory MFA enrollment view for PRE_MFA_SETUP sessions
  if (preMfaPrincipal && preMfaPrincipal.preMfaSetupOnly) {
    return (
      <div className="min-h-screen bg-[#F5F7FA] flex items-center justify-center p-4">
        <div className="w-full max-w-lg rounded-2xl border border-[#E2E8F0] bg-white p-6 shadow-sm space-y-5">
          <div className="flex items-start justify-between gap-3 border-b border-[#E2E8F0] pb-4">
            <div>
              <StatusBadge label="MFA ENROLLMENT REQUIRED" tone="warning" />
              <h1 className="mt-2 text-lg font-bold text-[#14243A]">
                Configure Two-Factor Authentication
              </h1>
              <p className="mt-1 text-xs text-[#64748B]">
                Signed in as <span className="font-semibold text-[#172033]">{preMfaPrincipal.email}</span>{' '}
                ({preMfaPrincipal.roles.join(', ')})
              </p>
            </div>
            <button
              type="button"
              onClick={handleLogoutPreMfa}
              className="rounded-lg border border-[#E2E8F0] px-3 py-1.5 text-xs font-semibold text-[#14243A] hover:bg-slate-50"
            >
              Sign Out
            </button>
          </div>

          {!mfaData ? (
            <div className="space-y-4">
              <p className="text-xs leading-relaxed text-[#64748B]">
                Privileged governance roles require hardware or app-based TOTP verification before
                accessing institutional FDR records, bank verifier keys, or release approvals.
              </p>
              <button
                type="button"
                disabled={busy}
                onClick={handleStartMfaEnroll}
                className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white"
              >
                {busy ? 'Generating TOTP Secret...' : 'Begin TOTP MFA Enrollment'}
              </button>
            </div>
          ) : (
            <form onSubmit={handleVerifyMfa} className="space-y-4">
              <div className="rounded-xl border border-[#E2E8F0] bg-[#F5F7FA] p-4 space-y-3 text-xs">
                <div>
                  <div className="font-semibold text-[#14243A]">1. Manual Secret Key (Base32)</div>
                  <code className="mt-1 block rounded border border-[#E2E8F0] bg-white px-2.5 py-1.5 font-mono text-[#0369A1] select-all">
                    {mfaData.base32Secret}
                  </code>
                </div>
                <div>
                  <div className="font-semibold text-[#14243A]">2. Authenticator URI</div>
                  <code className="mt-1 block break-all rounded border border-[#E2E8F0] bg-white px-2.5 py-1.5 font-mono text-[11px] text-[#64748B] select-all">
                    {mfaData.provisioningUri}
                  </code>
                </div>
                <div>
                  <div className="font-semibold text-[#14243A]">3. One-Time Recovery Codes</div>
                  <p className="text-[11px] text-[#64748B] mb-1.5">
                    Store these offline. Each code can only be used once.
                  </p>
                  <div className="grid grid-cols-2 gap-1.5 font-mono text-[11px]">
                    {mfaData.recoveryCodes.map((c) => (
                      <div
                        key={c}
                        className="rounded border border-[#E2E8F0] bg-white px-2 py-1 text-[#172033]"
                      >
                        {c}
                      </div>
                    ))}
                  </div>
                </div>
              </div>

              <div>
                <label htmlFor="enroll-totp" className="block text-xs font-semibold text-[#14243A] mb-1">
                  Enter 6-Digit Verification Code *
                </label>
                <input
                  id="enroll-totp"
                  inputMode="numeric"
                  value={enrollTotp}
                  onChange={(e) => setEnrollTotp(e.target.value)}
                  placeholder="000000"
                  required
                  className="w-full rounded-lg border border-[#E2E8F0] bg-white px-3 py-2 text-sm font-mono tracking-widest text-[#172033]"
                />
              </div>

              <button
                type="submit"
                disabled={busy}
                className="w-full rounded-lg bg-[#15803D] hover:bg-emerald-800 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white"
              >
                {busy ? 'Verifying Code...' : 'Verify & Activate Session'}
              </button>
            </form>
          )}

          {err && <AlertBanner tone="danger" title="MFA Error" detail={err} />}
          {msg && <AlertBanner tone="success" title="Status" detail={msg} />}
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen grid grid-cols-1 lg:grid-cols-12 bg-[#F5F7FA]">
      {/* Deep Navy Branding Panel */}
      <div className="lg:col-span-5 bg-[#0B1728] text-white p-8 md:p-12 flex flex-col justify-between">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[#2563EB] text-white">
            <ShieldCheckIcon className="w-6 h-6" />
          </div>
          <div>
            <div className="text-base font-bold tracking-tight">Claim-Split FDR Ledger</div>
            <div className="text-xs text-slate-400">Institutional Governance &amp; Audit Platform</div>
          </div>
        </div>

        <div className="my-10 space-y-6">
          <h1 className="text-2xl md:text-3xl font-bold leading-tight text-white">
            Independent Financial Verification &amp; Tamper-Evident Governance
          </h1>
          <p className="text-sm leading-relaxed text-slate-300">
            Enforces strict separation between institution-submitted deposit claims, untrusted OCR
            drafts, and cryptographically signed bank attestations.
          </p>
          <ul className="space-y-3 text-xs text-slate-300">
            <li className="flex items-center gap-2.5">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              Server-side RBAC, multi-tenant ABAC &amp; mandatory TOTP MFA
            </li>
            <li className="flex items-center gap-2.5">
              <span className="h-1.5 w-1.5 rounded-full bg-sky-400" />
              Three-person release governance (Requester ≠ Reviewer ≠ Approver)
            </li>
            <li className="flex items-center gap-2.5">
              <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
              SHA-256 hash-chained decision ledger with serialized head locking
            </li>
          </ul>
        </div>

        <div className="text-[11px] text-slate-400 border-t border-[#233A55] pt-4">
          Protected by Spring Session JDBC, CSRF token validation &amp; Argon2id credentials.
        </div>
      </div>

      {/* Light Enterprise Login Workspace */}
      <div className="lg:col-span-7 flex items-center justify-center p-6 md:p-12">
        <div className="w-full max-w-md rounded-2xl border border-[#E2E8F0] bg-white shadow-sm overflow-hidden">
          <div className="grid grid-cols-4 border-b border-[#E2E8F0] bg-slate-50 text-xs font-semibold">
            {(
              [
                ['LOGIN', 'Sign In'],
                ['INVITE', 'Accept Invite'],
                ['RESET', 'Reset'],
                ['BOOTSTRAP', 'Bootstrap'],
              ] as [AuthTab, string][]
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => {
                  setTab(key);
                  setErr(null);
                  setMsg(null);
                }}
                className={`py-3 transition ${
                  tab === key
                    ? 'bg-white text-[#2563EB] border-b-2 border-[#2563EB]'
                    : 'text-[#64748B] hover:text-[#172033]'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="p-6 md:p-8 space-y-5">
            {tab === 'LOGIN' && (
              <form onSubmit={handleLogin} className="space-y-4">
                <div>
                  <h2 className="text-lg font-bold text-[#14243A]">Sign in to your account</h2>
                  <p className="text-xs text-[#64748B] mt-0.5">
                    Enter your institutional or regulatory credentials.
                  </p>
                </div>

                <div>
                  <label htmlFor="login-email" className="block text-xs font-semibold text-[#14243A] mb-1">
                    Email Address *
                  </label>
                  <input
                    id="login-email"
                    type="email"
                    required
                    autoComplete="username"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="name@organization.org"
                    className="w-full rounded-lg border border-[#E2E8F0] bg-white px-3 py-2 text-sm text-[#172033] focus:border-[#2563EB]"
                  />
                </div>

                <div>
                  <label htmlFor="login-password" className="block text-xs font-semibold text-[#14243A] mb-1">
                    Password *
                  </label>
                  <div className="relative">
                    <input
                      id="login-password"
                      type={showPassword ? 'text' : 'password'}
                      required
                      autoComplete="current-password"
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      placeholder="Enter your password"
                      className="w-full rounded-lg border border-[#E2E8F0] bg-white px-3 py-2 pr-14 text-sm text-[#172033] focus:border-[#2563EB]"
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword((s) => !s)}
                      className="absolute right-2.5 top-1/2 -translate-y-1/2 text-[11px] font-semibold text-[#64748B] hover:text-[#14243A]"
                    >
                      {showPassword ? 'Hide' : 'Show'}
                    </button>
                  </div>
                </div>

                <div>
                  <button
                    type="button"
                    onClick={() => setShowMfaInputs((v) => !v)}
                    className="text-xs font-medium text-[#2563EB] hover:underline"
                  >
                    {showMfaInputs ? 'Hide TOTP / Recovery fields' : 'Sign in with TOTP MFA or recovery code'}
                  </button>
                  {showMfaInputs && (
                    <div className="mt-2 grid grid-cols-2 gap-2.5">
                      <div>
                        <label htmlFor="login-totp" className="block text-[11px] font-medium text-[#64748B] mb-1">
                          TOTP Code
                        </label>
                        <input
                          id="login-totp"
                          inputMode="numeric"
                          value={mfaCode}
                          onChange={(e) => setMfaCode(e.target.value)}
                          placeholder="6-digit code"
                          className="w-full rounded-lg border border-[#E2E8F0] px-2.5 py-1.5 text-xs font-mono text-[#172033]"
                        />
                      </div>
                      <div>
                        <label htmlFor="login-recovery" className="block text-[11px] font-medium text-[#64748B] mb-1">
                          Recovery Code
                        </label>
                        <input
                          id="login-recovery"
                          value={recoveryCode}
                          onChange={(e) => setRecoveryCode(e.target.value)}
                          placeholder="One-time code"
                          className="w-full rounded-lg border border-[#E2E8F0] px-2.5 py-1.5 text-xs font-mono text-[#172033]"
                        />
                      </div>
                    </div>
                  )}
                </div>

                <button
                  type="submit"
                  disabled={busy}
                  className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2.5 text-sm font-semibold text-white transition"
                >
                  {busy ? 'Authenticating...' : 'Sign In'}
                </button>
              </form>
            )}

            {tab === 'INVITE' && (
              <form onSubmit={handleAcceptInvite} className="space-y-3.5">
                <div>
                  <h2 className="text-lg font-bold text-[#14243A]">Accept Invitation</h2>
                  <p className="text-xs text-[#64748B]">Activate your invited governance account.</p>
                </div>
                <input
                  required
                  value={invToken}
                  onChange={(e) => setInvToken(e.target.value)}
                  placeholder="Invitation Token"
                  className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono text-[#172033]"
                />
                <input
                  required
                  value={invName}
                  onChange={(e) => setInvName(e.target.value)}
                  placeholder="Full Name"
                  className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                />
                <input
                  type="password"
                  required
                  value={invPassword}
                  onChange={(e) => setInvPassword(e.target.value)}
                  placeholder="Password (12+ characters)"
                  className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                />
                <button
                  type="submit"
                  disabled={busy}
                  className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 disabled:opacity-50 px-4 py-2.5 text-xs font-semibold text-white"
                >
                  {busy ? 'Activating...' : 'Accept Invitation'}
                </button>
              </form>
            )}

            {tab === 'RESET' && (
              <div className="space-y-4">
                <div>
                  <h2 className="text-lg font-bold text-[#14243A]">Reset Password</h2>
                  <p className="text-xs text-[#64748B]">Request and confirm a secure password reset token.</p>
                </div>
                <form onSubmit={handlePasswordResetReq} className="space-y-2.5">
                  <div className="text-xs font-bold text-[#14243A]">Step 1: Request Password Reset</div>
                  <input
                    type="email"
                    required
                    value={resetEmail}
                    onChange={(e) => setResetEmail(e.target.value)}
                    placeholder="Account email"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg border border-[#E2E8F0] bg-slate-50 hover:bg-slate-100 px-3 py-2 text-xs font-semibold text-[#14243A]"
                  >
                    Request Reset Token
                  </button>
                </form>

                <form onSubmit={handlePasswordResetConfirm} className="space-y-2.5 border-t border-[#E2E8F0] pt-3">
                  <div className="text-xs font-bold text-[#14243A]">Step 2: Confirm Reset</div>
                  <input
                    required
                    value={resetToken}
                    onChange={(e) => setResetToken(e.target.value)}
                    placeholder="Reset Token"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono text-[#172033]"
                  />
                  <input
                    type="password"
                    required
                    value={resetNewPass}
                    onChange={(e) => setResetNewPass(e.target.value)}
                    placeholder="New Password (12+ chars)"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg bg-[#2563EB] hover:bg-blue-700 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Update Password
                  </button>
                </form>
              </div>
            )}

            {tab === 'BOOTSTRAP' && (
              <div className="space-y-4">
                <div>
                  <h2 className="text-lg font-bold text-[#14243A]">Platform Bootstrap</h2>
                  <p className="text-xs text-[#64748B]">One-time initial SUPER_ADMIN provisioning.</p>
                </div>
                <form onSubmit={handleBootstrapInit} className="space-y-2.5">
                  <div className="text-xs font-bold text-[#14243A]">Step 1: Initialize Platform Admin</div>
                  <input
                    type="email"
                    required
                    value={bsEmail}
                    onChange={(e) => setBsEmail(e.target.value)}
                    placeholder="admin@organization.org"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <input
                    required
                    value={bsName}
                    onChange={(e) => setBsName(e.target.value)}
                    placeholder="Full Name"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg bg-[#14243A] hover:bg-[#233A55] disabled:opacity-50 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Initialize Bootstrap
                  </button>
                </form>

                {issuedBootstrapToken && (
                  <AlertBanner
                    tone="warning"
                    title="One-Time Activation Token"
                    detail={issuedBootstrapToken}
                  />
                )}

                <form onSubmit={handleBootstrapActivate} className="space-y-2.5 border-t border-[#E2E8F0] pt-3">
                  <div className="text-xs font-bold text-[#14243A]">Step 2: Set Password</div>
                  <input
                    required
                    value={bsToken}
                    onChange={(e) => setBsToken(e.target.value)}
                    placeholder="Activation Token"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono text-[#172033]"
                  />
                  <input
                    type="password"
                    required
                    value={bsPassword}
                    onChange={(e) => setBsPassword(e.target.value)}
                    placeholder="Strong Password (12+ chars)"
                    className="w-full rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs text-[#172033]"
                  />
                  <button
                    type="submit"
                    disabled={busy}
                    className="w-full rounded-lg bg-[#15803D] hover:bg-emerald-800 disabled:opacity-50 px-3 py-2 text-xs font-semibold text-white"
                  >
                    Activate Administrator
                  </button>
                </form>
              </div>
            )}

            {err && <AlertBanner tone="danger" title="Authentication Error" detail={err} />}
            {msg && <AlertBanner tone="success" title="Update" detail={msg} />}
          </div>
        </div>
      </div>
    </div>
  );
};
