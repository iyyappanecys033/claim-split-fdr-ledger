import type {
  AttestationPayload,
  Claim,
  DemoRole,
  InstrumentDetail,
  InstrumentSummary,
  LedgerEntry,
  LedgerVerifyResult,
} from './types';

async function request<T>(
  path: string,
  options: RequestInit = {},
  role: DemoRole = 'INSTITUTION_USER',
  actorId = 'demo-ui-user',
): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set('X-Demo-Role', role);
  headers.set('X-Actor-Id', actorId);
  if (!(options.body instanceof FormData) && !headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }

  const res = await fetch(path, { ...options, headers });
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
  return res.json() as Promise<T>;
}

export function listInstruments(): Promise<InstrumentSummary[]> {
  return request('/api/fdrs', {}, 'AUDITOR');
}

export function registerInstrument(
  institutionId: string,
  fdrRefNo: string,
  role: DemoRole,
): Promise<InstrumentSummary> {
  return request(
    '/api/fdrs',
    { method: 'POST', body: JSON.stringify({ institutionId, fdrRefNo }) },
    role,
  );
}

export function getInstrumentDetail(id: number): Promise<InstrumentDetail> {
  return request(`/api/fdrs/${id}`, {}, 'AUDITOR');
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
  role: DemoRole,
): Promise<Claim> {
  return request(`/api/fdrs/${id}/claims`, { method: 'POST', body: JSON.stringify(body) }, role);
}

export function uploadDocument(
  id: number,
  file: File,
  role: DemoRole,
): Promise<{ instrumentId: number; extractionStatus: string; storageKey: string }> {
  const form = new FormData();
  form.append('file', file);
  return request(`/api/fdrs/${id}/document`, { method: 'POST', body: form }, role);
}

export function requestRelease(id: number, reason: string, role: DemoRole): Promise<InstrumentSummary> {
  return request(
    `/api/fdrs/${id}/release-request`,
    { method: 'POST', body: JSON.stringify({ reason }) },
    role,
  );
}

export function decideRelease(
  id: number,
  decision: 'APPROVED' | 'REJECTED',
  reason: string,
  role: DemoRole,
): Promise<InstrumentSummary> {
  return request(
    `/api/fdrs/${id}/release-decision`,
    { method: 'POST', body: JSON.stringify({ decision, reason }) },
    role,
    'regulator-1',
  );
}

export function sendAttestation(
  payload: AttestationPayload,
  signatureHex: string,
  idempotencyKey: string,
): Promise<unknown> {
  return request('/api/attestations', {
    method: 'POST',
    headers: {
      'X-Attestation-Signature': signatureHex,
      'Idempotency-Key': idempotencyKey,
    },
    body: JSON.stringify(payload),
  });
}

export function verifyLedger(): Promise<LedgerVerifyResult> {
  return request('/api/ledger/verify', {}, 'AUDITOR');
}

export function listLedger(): Promise<LedgerEntry[]> {
  return request('/api/ledger', {}, 'AUDITOR');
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
