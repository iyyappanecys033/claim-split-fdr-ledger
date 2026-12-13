import { useCallback, useEffect, useState } from 'react';
import { getMe, listInstruments, logout, verifyLedger } from './api';
import { LoginPanel } from './components/LoginPanel';
import { AppShell } from './components/layout/AppShell';
import {
  ErrorState,
  LoadingSkeleton,
  PermissionDenied,
} from './components/ui/DesignSystem';
import {
  BankVerifiersAdminPage,
  ProfileSecurityPage,
  UsersRolesAdminPage,
} from './pages/AdminPages';
import { AuditLedgerPage } from './pages/AuditLedgerPage';
import { FdrDetailPage } from './pages/FdrDetailPage';
import { FdrRegistryPage } from './pages/FdrRegistryPage';
import {
  AttestationConsolePage,
  GovernanceQueuePage,
} from './pages/GovernanceQueuesPage';
import { RoleDashboardPage } from './pages/RoleDashboardPage';
import { type AppRoute, parseRoute, routeToPath } from './router';
import type {
  AuthenticatedPrincipal,
  InstrumentSummary,
  LedgerVerifyResult,
} from './types';

function breadcrumbForRoute(route: AppRoute): string {
  switch (route.page) {
    case 'dashboard':
      return 'Overview / Dashboard';
    case 'fdrs':
      return 'FDR Operations / Registry';
    case 'fdr-detail':
      return `FDR Operations / Instrument #${route.id}`;
    case 'discrepancies':
      return 'FDR Operations / Discrepancies';
    case 'attestations':
      return 'Bank Verification / Attestations';
    case 'evidence':
      return 'Bank Verification / Release Evidence';
    case 'reviews':
      return 'Release Governance / Review Queue';
    case 'approvals':
      return 'Release Governance / Final Approvals';
    case 'ledger':
      return 'Audit & Compliance / Decision Ledger';
    case 'admin-verifiers':
      return 'Administration / Bank Verifier Keys';
    case 'admin-users':
      return 'Administration / Users & Permissions';
    case 'profile':
      return 'Account / Profile & Security';
  }
}

export default function App() {
  const [principal, setPrincipal] = useState<AuthenticatedPrincipal | null>(null);
  const [authChecked, setAuthChecked] = useState(false);

  const [route, setRoute] = useState<AppRoute>(() =>
    parseRoute(window.location.pathname),
  );

  const [instruments, setInstruments] = useState<InstrumentSummary[]>([]);
  const [ledgerVerify, setLedgerVerify] = useState<LedgerVerifyResult | null>(null);
  const [dataLoading, setDataLoading] = useState(false);
  const [dataError, setDataError] = useState<string | null>(null);

  const navigate = useCallback((next: AppRoute) => {
    setRoute(next);
    const targetPath = routeToPath(next);
    if (window.location.pathname !== targetPath) {
      window.history.pushState(null, '', targetPath);
    }
  }, []);

  useEffect(() => {
    const onPopState = () => {
      setRoute(parseRoute(window.location.pathname));
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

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

  const isWorkspaceReady = principal !== null && !principal.preMfaSetupOnly;

  const loadWorkspaceData = useCallback(async () => {
    if (!isWorkspaceReady || !principal) return;
    const canReadFdrs = principal.roles.some((r) =>
      [
        'INSTITUTION_USER',
        'INSTITUTION_ADMIN',
        'BANK_VERIFIER',
        'REGULATOR_REVIEWER',
        'REGULATOR_APPROVER',
        'AUDITOR',
      ].includes(r),
    );
    setDataError(null);
    if (canReadFdrs) {
      setDataLoading(true);
      try {
        const list = await listInstruments();
        setInstruments(list);
      } catch (err) {
        setDataError(
          err instanceof Error ? err.message : 'Unable to load FDR instruments.',
        );
        setInstruments([]);
      } finally {
        setDataLoading(false);
      }
    } else {
      setInstruments([]);
      setDataLoading(false);
    }

    const canVerifyLedger = principal.roles.some((r) =>
      [
        'AUDITOR',
        'REGULATOR_REVIEWER',
        'REGULATOR_APPROVER',
      ].includes(r),
    );
    if (canVerifyLedger) {
      try {
        const verify = await verifyLedger();
        setLedgerVerify(verify);
      } catch {
        setLedgerVerify(null);
      }
    } else {
      setLedgerVerify(null);
    }
  }, [isWorkspaceReady, principal]);

  useEffect(() => {
    loadWorkspaceData();
  }, [loadWorkspaceData]);

  async function handleLogout() {
    try {
      await logout();
    } catch {
      // ignore network/session errors on sign-out
    }
    setPrincipal(null);
    setInstruments([]);
    setLedgerVerify(null);
    setDataError(null);
    navigate({ page: 'dashboard' });
  }

  if (!authChecked) {
    return (
      <div className="min-h-screen bg-[#F5F7FA] flex items-center justify-center p-6">
        <div className="w-full max-w-md space-y-4">
          <LoadingSkeleton rows={4} />
        </div>
      </div>
    );
  }

  if (!isWorkspaceReady) {
    return (
      <LoginPanel
        preMfaPrincipal={principal?.preMfaSetupOnly ? principal : null}
        onAuthenticated={() => {
          checkSession();
        }}
      />
    );
  }

  const roles = principal.roles;
  const hasAny = (...allowed: string[]) =>
    roles.some((role) => allowed.includes(role));

  function renderPage() {
    if (dataError && route.page !== 'profile' && route.page !== 'ledger') {
      return <ErrorState message={dataError} onRetry={loadWorkspaceData} />;
    }

    if (
      dataLoading &&
      instruments.length === 0 &&
      (route.page === 'dashboard' ||
        route.page === 'fdrs' ||
        route.page === 'discrepancies' ||
        route.page === 'reviews' ||
        route.page === 'evidence' ||
        route.page === 'approvals' ||
        route.page === 'attestations')
    ) {
      return <LoadingSkeleton rows={6} />;
    }

    switch (route.page) {
      case 'dashboard':
        return (
          <RoleDashboardPage
            principal={principal!}
            instruments={instruments}
            ledgerVerify={ledgerVerify}
            onNavigate={navigate}
          />
        );
      case 'fdrs':
        if (
          !hasAny(
            'INSTITUTION_USER',
            'INSTITUTION_ADMIN',
            'BANK_VERIFIER',
            'REGULATOR_REVIEWER',
            'REGULATOR_APPROVER',
            'AUDITOR',
          )
        ) {
          return <PermissionDenied />;
        }
        return (
          <FdrRegistryPage
            instruments={instruments}
            canCreate={hasAny('INSTITUTION_USER')}
            onNavigate={navigate}
            onRefresh={loadWorkspaceData}
          />
        );
      case 'fdr-detail':
        if (
          !hasAny(
            'INSTITUTION_USER',
            'INSTITUTION_ADMIN',
            'BANK_VERIFIER',
            'REGULATOR_REVIEWER',
            'REGULATOR_APPROVER',
            'AUDITOR',
          )
        ) {
          return <PermissionDenied />;
        }
        return (
          <FdrDetailPage
            instrumentId={route.id}
            userRoles={roles}
            onNavigate={navigate}
            onRefreshList={loadWorkspaceData}
          />
        );
      case 'discrepancies':
        if (
          !hasAny(
            'INSTITUTION_USER',
            'INSTITUTION_ADMIN',
            'REGULATOR_REVIEWER',
            'REGULATOR_APPROVER',
            'AUDITOR',
          )
        ) {
          return <PermissionDenied />;
        }
        return (
          <GovernanceQueuePage
            title="Discrepancy Watch"
            subtitle="Monitor claim-vs-attestation mismatches and open governance exceptions."
            instruments={instruments}
            filterMode="ALL"
            onNavigate={navigate}
          />
        );
      case 'attestations':
        if (!hasAny('BANK_VERIFIER')) {
          return <PermissionDenied />;
        }
        return (
          <AttestationConsolePage
            instruments={instruments}
            onRefresh={loadWorkspaceData}
          />
        );
      case 'evidence':
        if (!hasAny('BANK_VERIFIER')) {
          return <PermissionDenied />;
        }
        return (
          <GovernanceQueuePage
            title="Bank Release Evidence"
            subtitle="Instruments with pending release requests awaiting independent bank release evidence."
            instruments={instruments}
            filterMode="RELEASE_REQUESTED"
            onNavigate={navigate}
          />
        );
      case 'reviews':
        if (!hasAny('REGULATOR_REVIEWER')) {
          return <PermissionDenied />;
        }
        return (
          <GovernanceQueuePage
            title="Regulatory Review Queue"
            subtitle="Perform independent regulatory review prior to final release approval."
            instruments={instruments}
            filterMode="RELEASE_REQUESTED"
            onNavigate={navigate}
          />
        );
      case 'approvals':
        if (!hasAny('REGULATOR_APPROVER')) {
          return <PermissionDenied />;
        }
        return (
          <GovernanceQueuePage
            title="Final Approval Queue"
            subtitle="Authorize final FDR release after bank evidence and independent regulatory review."
            instruments={instruments}
            filterMode="RELEASE_REQUESTED"
            onNavigate={navigate}
          />
        );
      case 'ledger':
        if (
          !hasAny(
            'AUDITOR',
            'REGULATOR_REVIEWER',
            'REGULATOR_APPROVER',
          )
        ) {
          return <PermissionDenied />;
        }
        return <AuditLedgerPage />;
      case 'admin-verifiers':
        if (!hasAny('SUPER_ADMIN', 'SECURITY_ADMIN', 'AUDITOR')) {
          return <PermissionDenied />;
        }
        return <BankVerifiersAdminPage />;
      case 'admin-users':
        if (!hasAny('SUPER_ADMIN', 'SECURITY_ADMIN', 'INSTITUTION_ADMIN')) {
          return <PermissionDenied />;
        }
        return <UsersRolesAdminPage />;
      case 'profile':
        return (
          <ProfileSecurityPage
            principal={principal!}
            onRefresh={checkSession}
          />
        );
    }
  }

  return (
    <AppShell
      principal={principal}
      currentRoute={route}
      breadcrumb={breadcrumbForRoute(route)}
      onNavigate={navigate}
      onLogout={handleLogout}
    >
      {renderPage()}
    </AppShell>
  );
}
