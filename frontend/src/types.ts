export type LifecycleState =
  | 'UNATTESTED'
  | 'ACTIVE'
  | 'EXPIRING_SOON'
  | 'MATURED'
  | 'RENEWED'
  | 'RELEASE_REQUESTED'
  | 'RELEASED';

export type ExtractionStatus = 'NONE' | 'DRAFT_PENDING' | 'EXTRACTED' | 'EXTRACTION_FAILED';

export type DemoRole = 'INSTITUTION_USER' | 'REGULATOR_APPROVER' | 'AUDITOR';

export interface AuthenticatedPrincipal {
  userId: number;
  email: string;
  status: string;
  roles: string[];
  preMfaSetupOnly: boolean;
}

export interface LoginOutcome {
  userId: number;
  email: string;
  status: string;
  roles: string[];
  preMfaSetupOnly: boolean;
}

export interface MfaEnrollOutcome {
  base32Secret: string;
  provisioningUri: string;
  recoveryCodes: string[];
}

export interface BootstrapInitOutcome {
  userId: number;
  email: string;
  oneTimeActivationToken: string;
  expiresAt: string;
}

export interface InstrumentSummary {
  id: number;
  institutionId: string;
  fdrRefNo: string;
  lifecycleState: LifecycleState;
  extractionStatus: ExtractionStatus;
  createdAt: string;
}

export interface Claim {
  id: number;
  claimVersion: number;
  fdrRefNo: string | null;
  bankCode: string;
  amountPaise: number;
  issueDate: string | null;
  maturityDate: string;
  source: 'MANUAL' | 'EXTRACTOR';
  confidenceJson: string | null;
  needsReview: boolean;
  createdBy: string;
  createdAt: string;
}

export interface AttestationView {
  id: number;
  idempotencyKey: string;
  asOfTs: string;
  bankCode: string;
  amountPaise: number;
  issueDate: string | null;
  maturityDate: string;
  attestedStatus: 'ACTIVE' | 'MATURED' | 'RENEWED' | 'CLOSED' | 'SUSPENDED';
  payloadDigest: string;
  createdAt: string;
}

export interface Discrepancy {
  code: string;
  claimedVal: string | null;
  attestedVal: string | null;
}

export interface ReleaseApproval {
  id: number;
  approverId: string;
  decision: 'REQUESTED' | 'APPROVED' | 'REJECTED';
  reason: string | null;
  decidedAt: string;
}

export interface InstrumentDetail {
  id: number;
  institutionId: string;
  fdrRefNo: string;
  lifecycleState: LifecycleState;
  extractionStatus: ExtractionStatus;
  version: number;
  latestClaim: Claim | null;
  claimHistory: Claim[];
  latestAttestation: AttestationView | null;
  openDiscrepancies: Discrepancy[];
  releaseHistory: ReleaseApproval[];
}

export interface ReleaseEvidenceView {
  id: number;
  instrumentId: number;
  institutionPkId: number;
  keyId: string | null;
  evidenceType: string;
  verificationStatus: 'PENDING' | 'VERIFIED' | 'REJECTED' | 'REVOKED';
  verifiedByPrincipal: string;
  verifiedAt: string | null;
  payloadDigest: string;
  notes: string | null;
  revokedAt: string | null;
  revocationReason: string | null;
  expiresAt: string | null;
  createdAt: string;
}

export interface BankVerifierView {
  id: number;
  bankCode: string;
  keyId: string;
  status: 'ACTIVE' | 'ROTATING' | 'REVOKED';
  validFrom: string;
  validUntil: string | null;
  revokedAt: string | null;
  createdAt: string;
}

export interface BankVerifierProvisionResult {
  id: number;
  bankCode: string;
  keyId: string;
  status: 'ACTIVE' | 'ROTATING' | 'REVOKED';
  validFrom: string;
  validUntil: string | null;
  oneTimeHmacSecret: string;
}

export interface LedgerVerifyResult {
  valid: boolean;
  checkedCount: number;
  firstBrokenId: number | null;
}

export interface LedgerEntry {
  id: number;
  instrumentId: number;
  eventType: string;
  payloadJson: string;
  prevHash: string;
  entryHash: string;
  createdAt: string;
}

export interface AttestationPayload {
  instrumentId: number;
  asOfTs: string;
  bankCode: string;
  amountPaise: number;
  issueDate: string | null;
  maturityDate: string;
  attestedStatus: 'ACTIVE' | 'MATURED' | 'RENEWED' | 'CLOSED' | 'SUSPENDED';
}
