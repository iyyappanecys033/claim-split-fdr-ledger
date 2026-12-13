import React, { useCallback, useEffect, useState } from 'react';
import {
  createInvitation,
  listBankVerifiers,
  provisionBankVerifier,
  revokeBankVerifier,
  rotateBankVerifier,
  selectActiveInstitution,
} from '../api';
import type { AuthenticatedPrincipal, BankVerifierView } from '../types';
import {
  AlertBanner,
  ConfirmationDialog,
  EmptyState,
  PageHeader,
  StatusBadge,
} from '../components/ui/DesignSystem';

export const BankVerifiersAdminPage: React.FC = () => {
  const [verifiers, setVerifiers] = useState<BankVerifierView[]>([]);
  const [bankCode, setBankCode] = useState('HDFC');
  const [keyId, setKeyId] = useState(`hdfc-key-${Date.now().toString().slice(-4)}`);
  const [oneTimeSecret, setOneTimeSecret] = useState<string | null>(null);
  const [confirmRevoke, setConfirmRevoke] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setVerifiers(await listBankVerifiers());
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Unable to load bank verifiers');
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  async function handleProvision(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    setOneTimeSecret(null);
    try {
      const res = await provisionBankVerifier(bankCode.trim(), keyId.trim());
      setOneTimeSecret(res.oneTimeHmacSecret);
      setMsg(`Provisioned ${res.bankCode} key '${res.keyId}'.`);
      setKeyId(`${bankCode.trim().toLowerCase()}-key-${Date.now().toString().slice(-4)}`);
      load();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Provisioning failed');
    }
  }

  async function handleRotate(existingKeyId: string) {
    setErr(null);
    setMsg(null);
    setOneTimeSecret(null);
    try {
      const res = await rotateBankVerifier(
        existingKeyId,
        `${existingKeyId}-r${Date.now().toString().slice(-3)}`,
        24,
      );
      setOneTimeSecret(res.oneTimeHmacSecret);
      setMsg(`Rotated '${existingKeyId}' -> '${res.keyId}' (24h overlap).`);
      load();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Rotation failed');
    }
  }

  return (
    <div className="space-y-5">
      <PageHeader
        title="Bank Verifier Key Management"
        subtitle="AES-256-GCM encrypted per-bank HMAC-SHA256 identities with rotation and instant revocation."
      />

      {msg && <AlertBanner tone="success" title="Success" detail={msg} />}
      {err && <AlertBanner tone="danger" title="Error" detail={err} />}
      {oneTimeSecret && (
        <AlertBanner
          tone="warning"
          title="One-Time HMAC Secret (Save now — never shown again)"
          detail={oneTimeSecret}
        />
      )}

      <form
        onSubmit={handleProvision}
        className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs grid grid-cols-1 sm:grid-cols-3 gap-3"
      >
        <input
          value={bankCode}
          onChange={(e) => setBankCode(e.target.value)}
          placeholder="Bank Code (e.g. HDFC)"
          required
          className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
        />
        <input
          value={keyId}
          onChange={(e) => setKeyId(e.target.value)}
          placeholder="Key ID"
          required
          className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
        />
        <button
          type="submit"
          className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white"
        >
          Provision Bank Key
        </button>
      </form>

      <div className="rounded-xl border border-[#E2E8F0] bg-white shadow-xs overflow-hidden">
        {verifiers.length === 0 ? (
          <div className="p-6">
            <EmptyState
              title="No bank verifier keys provisioned"
              description="Provision a bank key above to enable signed bank attestations."
            />
          </div>
        ) : (
          <table className="w-full text-left text-xs">
            <thead className="bg-slate-50 text-[11px] font-semibold uppercase text-[#64748B] border-b border-[#E2E8F0]">
              <tr>
                <th className="px-4 py-3">Key ID</th>
                <th className="px-4 py-3">Bank Code</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Valid From</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E2E8F0]">
              {verifiers.map((v) => (
                <tr key={v.id}>
                  <td className="px-4 py-3 font-mono font-semibold text-[#14243A]">{v.keyId}</td>
                  <td className="px-4 py-3">{v.bankCode}</td>
                  <td className="px-4 py-3">
                    <StatusBadge
                      label={v.status}
                      tone={v.status === 'ACTIVE' ? 'success' : v.status === 'ROTATING' ? 'warning' : 'danger'}
                    />
                  </td>
                  <td className="px-4 py-3 text-[#64748B] tabular-nums">
                    {new Date(v.validFrom).toLocaleString()}
                  </td>
                  <td className="px-4 py-3 text-right space-x-2">
                    {v.status !== 'REVOKED' && (
                      <>
                        <button
                          type="button"
                          onClick={() => handleRotate(v.keyId)}
                          className="text-xs font-semibold text-[#D97706] hover:underline"
                        >
                          Rotate
                        </button>
                        <button
                          type="button"
                          onClick={() => setConfirmRevoke(v.keyId)}
                          className="text-xs font-semibold text-[#DC2626] hover:underline"
                        >
                          Revoke
                        </button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <ConfirmationDialog
        open={confirmRevoke !== null}
        title="Revoke Bank Verifier Key"
        description={`Immediately revoke key '${confirmRevoke}'? Future attestations and release evidence signed by this key will be rejected (401).`}
        confirmLabel="Revoke Key"
        danger
        onCancel={() => setConfirmRevoke(null)}
        onConfirm={async () => {
          if (!confirmRevoke) return;
          try {
            await revokeBankVerifier(confirmRevoke);
            setMsg(`Revoked key '${confirmRevoke}'.`);
            load();
          } catch (ex) {
            setErr(ex instanceof Error ? ex.message : 'Revocation failed');
          } finally {
            setConfirmRevoke(null);
          }
        }}
      />
    </div>
  );
};

export const UsersRolesAdminPage: React.FC = () => {
  const [email, setEmail] = useState('');
  const [roleName, setRoleName] = useState('INSTITUTION_USER');
  const [instId, setInstId] = useState('');
  const [token, setToken] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  async function handleInvite(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setToken(null);
    try {
      const res = await createInvitation(email.trim(), instId.trim() ? Number(instId) : null, roleName);
      setToken(res.invitationToken);
      setEmail('');
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Invitation failed');
    }
  }

  return (
    <div className="space-y-6">
      <PageHeader
        title="User Invitations & RBAC Policy Matrix"
        subtitle="Create single-use invitations and inspect server-enforced database roles."
      />

      {err && <AlertBanner tone="danger" title="Invitation Error" detail={err} />}
      {token && (
        <AlertBanner
          tone="success"
          title="One-Time Invitation Token Created"
          detail={token}
        />
      )}

      <form
        onSubmit={handleInvite}
        className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs grid grid-cols-1 md:grid-cols-4 gap-3"
      >
        <input
          type="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          placeholder="user@organization.org"
          className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
        />
        <select
          value={roleName}
          onChange={(e) => setRoleName(e.target.value)}
          className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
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
          value={instId}
          onChange={(e) => setInstId(e.target.value)}
          placeholder="Institution PK ID (optional)"
          className="rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs"
        />
        <button
          type="submit"
          className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white"
        >
          Create Invitation
        </button>
      </form>

      <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs overflow-x-auto">
        <h2 className="text-sm font-bold text-[#14243A] mb-3">
          Database-Backed Role Governance Summary (Enforced by Spring Security)
        </h2>
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-50 text-[11px] font-semibold uppercase text-[#64748B] border-b border-[#E2E8F0]">
            <tr>
              <th className="px-3 py-2">Role</th>
              <th className="px-3 py-2">Tenant Scope</th>
              <th className="px-3 py-2">MFA Required</th>
              <th className="px-3 py-2">Primary Capabilities</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#E2E8F0]">
            <tr><td className="px-3 py-2 font-semibold">INSTITUTION_USER</td><td className="px-3 py-2">Institution</td><td className="px-3 py-2">Optional</td><td className="px-3 py-2">Register FDR, upload PDF, submit claims, request release</td></tr>
            <tr><td className="px-3 py-2 font-semibold">INSTITUTION_ADMIN</td><td className="px-3 py-2">Institution</td><td className="px-3 py-2">Mandatory</td><td className="px-3 py-2">Invite &amp; manage institution users</td></tr>
            <tr><td className="px-3 py-2 font-semibold">BANK_VERIFIER</td><td className="px-3 py-2">Institution</td><td className="px-3 py-2">Optional</td><td className="px-3 py-2">Submit signed attestations &amp; release evidence</td></tr>
            <tr><td className="px-3 py-2 font-semibold">REGULATOR_REVIEWER</td><td className="px-3 py-2">Global</td><td className="px-3 py-2">Optional</td><td className="px-3 py-2">Independent review of release requests &amp; discrepancies</td></tr>
            <tr><td className="px-3 py-2 font-semibold">REGULATOR_APPROVER</td><td className="px-3 py-2">Global</td><td className="px-3 py-2">Mandatory</td><td className="px-3 py-2">Final release approval/rejection (3-person SoD)</td></tr>
            <tr><td className="px-3 py-2 font-semibold">AUDITOR</td><td className="px-3 py-2">Global (Read-Only)</td><td className="px-3 py-2">Optional</td><td className="px-3 py-2">Inspect FDRs, verify SHA-256 decision ledger</td></tr>
            <tr><td className="px-3 py-2 font-semibold">SUPER_ADMIN / SECURITY_ADMIN</td><td className="px-3 py-2">Platform</td><td className="px-3 py-2">Mandatory</td><td className="px-3 py-2">Bank verifier keys, user administration, security events</td></tr>
          </tbody>
        </table>
      </div>
    </div>
  );
};

export const ProfileSecurityPage: React.FC<{
  principal: AuthenticatedPrincipal;
  onRefresh: () => void;
}> = ({ principal, onRefresh }) => {
  const [instId, setInstId] = useState('');
  const [msg, setMsg] = useState<string | null>(null);
  const [err, setErr] = useState<string | null>(null);

  async function handleSwitch(e: React.FormEvent) {
    e.preventDefault();
    setErr(null);
    setMsg(null);
    try {
      const res = await selectActiveInstitution(Number(instId));
      setMsg(`Active session institution switched to #${res.activeInstitutionId}.`);
      onRefresh();
    } catch (ex) {
      setErr(ex instanceof Error ? ex.message : 'Switch failed');
    }
  }

  return (
    <div className="space-y-5 max-w-2xl">
      <PageHeader
        title="Profile & Session Security"
        subtitle="Server-verified identity, persisted role assignments, and active institution context."
      />
      {msg && <AlertBanner tone="success" title="Updated" detail={msg} />}
      {err && <AlertBanner tone="danger" title="Error" detail={err} />}

      <div className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3 text-xs">
        <div className="flex justify-between py-2 border-b border-[#E2E8F0]">
          <span className="text-[#64748B]">User ID</span>
          <span className="font-mono font-semibold">#{principal.userId}</span>
        </div>
        <div className="flex justify-between py-2 border-b border-[#E2E8F0]">
          <span className="text-[#64748B]">Email</span>
          <span className="font-semibold">{principal.email}</span>
        </div>
        <div className="flex justify-between py-2 border-b border-[#E2E8F0]">
          <span className="text-[#64748B]">Account Status</span>
          <StatusBadge label={principal.status} tone="success" />
        </div>
        <div className="flex justify-between py-2">
          <span className="text-[#64748B]">Persisted Roles</span>
          <span className="font-mono font-semibold text-[#0369A1]">
            {principal.roles.join(', ')}
          </span>
        </div>
      </div>

      <form
        onSubmit={handleSwitch}
        className="rounded-xl border border-[#E2E8F0] bg-white p-5 shadow-xs space-y-3"
      >
        <h2 className="text-sm font-bold text-[#14243A]">Switch Active Institution Context</h2>
        <p className="text-xs text-[#64748B]">
          Only institutions with an active server-side membership in <code>user_institutions</code> are permitted.
        </p>
        <div className="flex gap-2">
          <input
            type="number"
            required
            value={instId}
            onChange={(e) => setInstId(e.target.value)}
            placeholder="Institution PK ID"
            className="flex-1 rounded-lg border border-[#E2E8F0] px-3 py-2 text-xs font-mono"
          />
          <button
            type="submit"
            className="rounded-lg bg-[#2563EB] hover:bg-blue-700 px-4 py-2 text-xs font-semibold text-white"
          >
            Switch Institution
          </button>
        </div>
      </form>
    </div>
  );
};
