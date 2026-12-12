import type {
  AttestationPayload,
  AuthenticatedPrincipal,
  BankVerifierProvisionResult,
  BankVerifierView,
  BootstrapInitOutcome,
  Claim,
  DemoRole,
  InstrumentDetail,
  InstrumentSummary,
  LedgerEntry,
  LedgerVerifyResult,
  LoginOutcome,
  MfaEnrollOutcome,
  ReleaseEvidenceView,
} from './types';

function readCookie(name: string): string | null {
  const match = document.cookie
    .split('; ')
    .find((row) => row.startsWith(`${encodeURIComponent(name)}=`) || row.startsWith(`${name}=`));
  if (!match) return null;
  return decodeURIComponent(match.split('=').slice(1).join('='));
}

async function ensureCsrfToken(): Promise<string | null> {
  const fromCookie = readCookie('XSRF-TOKEN');
  if (fromCookie) return fromCookie;
  try {
    const res = await fetch('/api/auth/csrf', { credentials: 'include' });
    if (res.ok) {
      const data = (await res.json()) as { token?: string };
      return data.token ?? readCookie('XSRF-TOKEN');
    }
  } catch {
    // ignore
  }
  return null;
}

export interface RequestAuthContext {
  demoMode?: boolean;
  demoRole?: DemoRole;
  demoActorId?: string;
}

async function request<T>(
  path: string,
  options: RequestInit = {},
  authCtx: RequestAuthContext = {},
): Promise<T> {
  const method = (options.method ?? 'GET').toUpperCase();
  const headers = new Headers(options.headers);

  if (authCtx.demoMode && authCtx.demoRole) {
    headers.set('X-Demo-Role', authCtx.demoRole);
    headers.set('X-Actor-Id', authCtx.demoActorId ?? 'demo-ui-user');
  }

  if (!(options.body instanceof FormData) && !headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }

  const isMutating = !['GET', 'HEAD', 'OPTIONS'].includes(method);
  const isMachineEndpoint = path === '/api/attestations' || path === '/api/bank/release-evidence';
  if (isMutating && !isMachineEndpoint && !authCtx.demoMode) {
    const csrf = await ensureCsrfToken();
    if (csrf) {
      headers.set('X-XSRF-TOKEN', csrf);
    }
  }

  const res = await fetch(path, { ...options, headers, credentials: 'include' });
  if (!res.ok) {
    let message = `HTTP ${res.status}`;
    try {
      const problem = (await res.json()) as { title?: string; detail?: string };
      if (problem.title && problem.detail) {
        message = `${problem.title} — ${problem.detail}`;
      } else if (problem.detail || problem.title) {
        message = problem.detail || problem.title || message;
      }
    } catch {
      // ignore parse failure
    }
    throw new Error(`[${res.status}] ${message}`);
  }
  if (res.status === 204) {
    return undefined as T;
  }
  return res.json() as Promise<T>;
}

// --- Auth & Bootstrap ---

export function getMe(): Promise<AuthenticatedPrincipal> {
  return request('/api/auth/me');
}

export function login(
  email: string,
  password: string,
  mfaCode?: string,
  recoveryCode?: string,
): Promise<LoginOutcome> {
  return request('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({
      email,
      password,
      mfaCode: mfaCode || null,
      recoveryCode: recoveryCode || null,
    }),
  });
}

export function logout(): Promise<void> {
  return request('/api/auth/logout', { method: 'POST' });
}

export function enrollMfa(): Promise<MfaEnrollOutcome> {
  return request('/api/auth/mfa/enroll', { method: 'POST' });
}

export function verifyMfa(totpCode: string): Promise<LoginOutcome> {
  return request('/api/auth/mfa/verify', {
    method: 'POST',
    body: JSON.stringify({ totpCode }),
  });
}

export function bootstrapInit(email: string, fullName: string): Promise<BootstrapInitOutcome> {
  return request('/api/auth/bootstrap/init', {
    method: 'POST',
    body: JSON.stringify({ email, fullName }),
  });
}

export function bootstrapActivate(
  token: string,
  password: string,
): Promise<{ userId: number; status: string }> {
  return request('/api/auth/bootstrap/activate', {
    method: 'POST',
    body: JSON.stringify({ token, password }),
  });
}

export function createInvitation(
  email: string,
  institutionId: number | null,
  roleName: string,
): Promise<{ invitationToken: string; expiresAt: string }> {
  return request('/api/auth/invitations', {
    method: 'POST',
    body: JSON.stringify({ email, institutionId, roleName }),
  });
}

export function acceptInvitation(
  token: string,
  fullName: string,
  password: string,
): Promise<{ userId: number; status: string }> {
  return request('/api/auth/invitations/accept', {
    method: 'POST',
    body: JSON.stringify({ token, fullName, password }),
  });
}

export function selectActiveInstitution(
  institutionId: number,
): Promise<{ activeInstitutionId: number }> {
  return request('/api/auth/active-institution', {
    method: 'POST',
    body: JSON.stringify({ institutionId }),
  });
}

// --- FDR Instruments & Governance ---

export function listInstruments(authCtx: RequestAuthContext = {}): Promise<InstrumentSummary[]> {
  return request('/api/fdrs', {}, authCtx.demoMode ? { ...authCtx, demoRole: 'AUDITOR' } : {});
}

export function registerInstrument(
  institutionId: string,
  fdrRefNo: string,
  authCtx: RequestAuthContext = {},
): Promise<InstrumentSummary> {
  return request(
    '/api/fdrs',
    { method: 'POST', body: JSON.stringify({ institutionId, fdrRefNo }) },
    authCtx,
  );
}

export function getInstrumentDetail(
  id: number,
  authCtx: RequestAuthContext = {},
): Promise<InstrumentDetail> {
  return request(`/api/fdrs/${id}`, {}, authCtx.demoMode ? { ...authCtx, demoRole: 'AUDITOR' } : {});
}

export function submitClaim(
  id: number,
  body: {
    fdrRefNo: string;
    bankCode: string;
    amountPaise: number;
    issueDate: string | null;
    maturityDate: string;
  },
  authCtx: RequestAuthContext = {},
): Promise<Claim> {
  return request(`/api/fdrs/${id}/claims`, { method: 'POST', body: JSON.stringify(body) }, authCtx);
}

export function uploadDocument(
  id: number,
  file: File,
  authCtx: RequestAuthContext = {},
): Promise<{ instrumentId: number; extractionStatus: string; storageKey: string }> {
  const form = new FormData();
  form.append('file', file);
  return request(`/api/fdrs/${id}/document`, { method: 'POST', body: form }, authCtx);
}

export function requestRelease(
  id: number,
  reason: string,
  authCtx: RequestAuthContext = {},
): Promise<InstrumentSummary> {
  return request(
    `/api/fdrs/${id}/release-request`,
    { method: 'POST', body: JSON.stringify({ reason }) },
    authCtx,
  );
}

export function reviewRelease(
  id: number,
  decision: 'APPROVED' | 'REJECTED',
  reason: string,
): Promise<InstrumentSummary> {
  return request(`/api/fdrs/${id}/release-review`, {
    method: 'POST',
    body: JSON.stringify({ decision, reason }),
  });
}

export function decideRelease(
  id: number,
  decision: 'APPROVED' | 'REJECTED',
  reason: string,
  authCtx: RequestAuthContext = {},
): Promise<InstrumentSummary> {
  return request(
    `/api/fdrs/${id}/release-decision`,
    { method: 'POST', body: JSON.stringify({ decision, reason }) },
    authCtx.demoMode ? { ...authCtx, demoActorId: 'regulator-1' } : {},
  );
}

// --- Release Evidence & Bank Verifiers ---

export function listReleaseEvidence(id: number): Promise<ReleaseEvidenceView[]> {
  return request(`/api/fdrs/${id}/release-evidence`);
}

export function submitReleaseEvidence(
  id: number,
  body: { evidenceType: string; payloadDigest: string; notes?: string; expiresAt?: string | null },
): Promise<ReleaseEvidenceView> {
  return request(`/api/fdrs/${id}/release-evidence`, {
    method: 'POST',
    body: JSON.stringify(body),
  });
}

export function revokeReleaseEvidence(
  id: number,
  evidenceId: number,
  reason: string,
): Promise<ReleaseEvidenceView> {
  return request(`/api/fdrs/${id}/release-evidence/${evidenceId}/revoke`, {
    method: 'POST',
    body: JSON.stringify({ reason }),
  });
}

export function listBankVerifiers(): Promise<BankVerifierView[]> {
  return request('/api/bank-verifiers');
}

export function provisionBankVerifier(
  bankCode: string,
  keyId: string,
  hmacSecret?: string,
): Promise<BankVerifierProvisionResult> {
  return request('/api/bank-verifiers', {
    method: 'POST',
    body: JSON.stringify({
      bankCode,
      keyId,
      hmacSecret: hmacSecret || null,
    }),
  });
}

export function rotateBankVerifier(
  keyId: string,
  newKeyId: string,
  overlapHours = 24,
): Promise<BankVerifierProvisionResult> {
  return request(`/api/bank-verifiers/${encodeURIComponent(keyId)}/rotate`, {
    method: 'POST',
    body: JSON.stringify({ newKeyId, overlapHours }),
  });
}

export function revokeBankVerifier(keyId: string): Promise<BankVerifierView> {
  return request(`/api/bank-verifiers/${encodeURIComponent(keyId)}/revoke`, {
    method: 'POST',
  });
}

export function sendAttestation(
  payload: AttestationPayload,
  signatureHex: string,
  idempotencyKey: string,
  bankKeyId?: string,
): Promise<unknown> {
  const headers: Record<string, string> = {
    'X-Attestation-Signature': signatureHex,
    'Idempotency-Key': idempotencyKey,
  };
  if (bankKeyId && bankKeyId.trim()) {
    headers['X-Bank-Key-Id'] = bankKeyId.trim();
  }
  return request('/api/attestations', {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
  });
}

// --- Ledger ---

export function verifyLedger(authCtx: RequestAuthContext = {}): Promise<LedgerVerifyResult> {
  return request('/api/ledger/verify', {}, authCtx.demoMode ? { ...authCtx, demoRole: 'AUDITOR' } : {});
}

export function listLedger(authCtx: RequestAuthContext = {}): Promise<LedgerEntry[]> {
  return request('/api/ledger', {}, authCtx.demoMode ? { ...authCtx, demoRole: 'AUDITOR' } : {});
}

/**
 * Produces canonical JSON with alphabetically sorted top-level keys matching backend CanonicalJsonService.
 */
export function canonicalAttestationJson(payload: AttestationPayload): string {
  const sorted = {
    amountPaise: payload.amountPaise,
    asOfTs: payload.asOfTs,
    attestedStatus: payload.attestedStatus,
    bankCode: payload.bankCode,
    instrumentId: payload.instrumentId,
    issueDate: payload.issueDate,
    maturityDate: payload.maturityDate,
  };
  return JSON.stringify(sorted);
}

export async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    'raw',
    enc.encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('HMAC', key, enc.encode(message));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}
