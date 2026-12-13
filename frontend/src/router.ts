export type AppRoute =
  | { page: 'dashboard' }
  | { page: 'fdrs' }
  | { page: 'fdr-detail'; id: number }
  | { page: 'discrepancies' }
  | { page: 'reviews' }
  | { page: 'evidence' }
  | { page: 'approvals' }
  | { page: 'attestations' }
  | { page: 'ledger' }
  | { page: 'admin-verifiers' }
  | { page: 'admin-users' }
  | { page: 'profile' };

export function parseRoute(pathname: string): AppRoute {
  const clean = pathname.replace(/\/+$/, '') || '/dashboard';
  if (clean === '/' || clean === '/dashboard' || clean === '/login') return { page: 'dashboard' };
  if (clean === '/fdrs') return { page: 'fdrs' };
  const detailMatch = clean.match(/^\/fdrs\/(\d+)$/);
  if (detailMatch) return { page: 'fdr-detail', id: Number(detailMatch[1]) };
  if (clean === '/discrepancies') return { page: 'discrepancies' };
  if (clean === '/governance/reviews') return { page: 'reviews' };
  if (clean === '/governance/evidence') return { page: 'evidence' };
  if (clean === '/governance/approvals') return { page: 'approvals' };
  if (clean === '/attestations') return { page: 'attestations' };
  if (clean === '/ledger') return { page: 'ledger' };
  if (clean === '/admin/verifiers') return { page: 'admin-verifiers' };
  if (clean === '/admin/users') return { page: 'admin-users' };
  if (clean === '/profile') return { page: 'profile' };
  return { page: 'dashboard' };
}

export function routeToPath(route: AppRoute): string {
  switch (route.page) {
    case 'dashboard':
      return '/dashboard';
    case 'fdrs':
      return '/fdrs';
    case 'fdr-detail':
      return `/fdrs/${route.id}`;
    case 'discrepancies':
      return '/discrepancies';
    case 'reviews':
      return '/governance/reviews';
    case 'evidence':
      return '/governance/evidence';
    case 'approvals':
      return '/governance/approvals';
    case 'attestations':
      return '/attestations';
    case 'ledger':
      return '/ledger';
    case 'admin-verifiers':
      return '/admin/verifiers';
    case 'admin-users':
      return '/admin/users';
    case 'profile':
      return '/profile';
  }
}
