import React, { useState } from 'react';
import type { AppRoute } from '../../router';
import type { AuthenticatedPrincipal } from '../../types';
import {
  AlertTriangleIcon,
  ChainIcon,
  DashboardIcon,
  DocumentIcon,
  KeyIcon,
  MenuIcon,
  ScaleIcon,
  ShieldCheckIcon,
  UserCircleIcon,
  UsersIcon,
} from '../ui/Icons';

interface NavItem {
  label: string;
  route: AppRoute;
  matchPages: AppRoute['page'][];
  icon: React.ReactNode;
  visible: boolean;
}

interface NavGroup {
  title: string;
  items: NavItem[];
}

interface Props {
  principal: AuthenticatedPrincipal;
  currentRoute: AppRoute;
  breadcrumb: string;
  onNavigate: (route: AppRoute) => void;
  onLogout: () => void;
  children: React.ReactNode;
}

export const AppShell: React.FC<Props> = ({
  principal,
  currentRoute,
  breadcrumb,
  onNavigate,
  onLogout,
  children,
}) => {
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);

  const roles = principal.roles;
  const hasAny = (...r: string[]) => roles.some((role) => r.includes(role));

  const groups: NavGroup[] = [
    {
      title: 'Overview',
      items: [
        {
          label: 'Dashboard',
          route: { page: 'dashboard' },
          matchPages: ['dashboard'],
          icon: <DashboardIcon className="w-4 h-4 shrink-0" />,
          visible: true,
        },
      ],
    },
    {
      title: 'FDR Operations',
      items: [
        {
          label: 'FDR Registry',
          route: { page: 'fdrs' },
          matchPages: ['fdrs', 'fdr-detail'],
          icon: <DocumentIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny(
            'INSTITUTION_USER',
            'INSTITUTION_ADMIN',
            'BANK_VERIFIER',
            'REGULATOR_REVIEWER',
            'REGULATOR_APPROVER',
            'AUDITOR',
          ),
        },
        {
          label: 'Discrepancies',
          route: { page: 'discrepancies' },
          matchPages: ['discrepancies'],
          icon: <AlertTriangleIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('INSTITUTION_USER', 'INSTITUTION_ADMIN', 'REGULATOR_REVIEWER', 'REGULATOR_APPROVER', 'AUDITOR'),
        },
      ],
    },
    {
      title: 'Bank Verification',
      items: [
        {
          label: 'Bank Attestations',
          route: { page: 'attestations' },
          matchPages: ['attestations'],
          icon: <ShieldCheckIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('BANK_VERIFIER'),
        },
        {
          label: 'Bank Release Evidence',
          route: { page: 'evidence' },
          matchPages: ['evidence'],
          icon: <KeyIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('BANK_VERIFIER'),
        },
      ],
    },
    {
      title: 'Release Governance',
      items: [
        {
          label: 'Review Queue',
          route: { page: 'reviews' },
          matchPages: ['reviews'],
          icon: <ScaleIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('REGULATOR_REVIEWER'),
        },
        {
          label: 'Final Approvals',
          route: { page: 'approvals' },
          matchPages: ['approvals'],
          icon: <ShieldCheckIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('REGULATOR_APPROVER'),
        },
      ],
    },
    {
      title: 'Audit & Compliance',
      items: [
        {
          label: 'Audit Ledger & Verify',
          route: { page: 'ledger' },
          matchPages: ['ledger'],
          icon: <ChainIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('AUDITOR', 'REGULATOR_REVIEWER', 'REGULATOR_APPROVER'),
        },
      ],
    },
    {
      title: 'Administration',
      items: [
        {
          label: 'Bank Verifier Keys',
          route: { page: 'admin-verifiers' },
          matchPages: ['admin-verifiers'],
          icon: <KeyIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('SUPER_ADMIN', 'SECURITY_ADMIN', 'AUDITOR'),
        },
        {
          label: 'Users & Permissions',
          route: { page: 'admin-users' },
          matchPages: ['admin-users'],
          icon: <UsersIcon className="w-4 h-4 shrink-0" />,
          visible: hasAny('SUPER_ADMIN', 'SECURITY_ADMIN', 'INSTITUTION_ADMIN'),
        },
      ],
    },
  ];

  const visibleGroups = groups
    .map((g) => ({ ...g, items: g.items.filter((i) => i.visible) }))
    .filter((g) => g.items.length > 0);

  const sidebarContent = (
    <div className="flex h-full flex-col bg-[#0B1728] text-slate-200">
      <div className="flex h-16 items-center justify-between border-b border-[#233A55]/70 px-4">
        <div className="flex items-center gap-2.5 overflow-hidden">
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#2563EB] text-white">
            <ShieldCheckIcon className="w-5 h-5" />
          </div>
          {!collapsed && (
            <div className="truncate">
              <div className="text-sm font-bold tracking-tight text-white">Claim-Split</div>
              <div className="text-[10px] uppercase tracking-widest text-slate-400">FDR Ledger</div>
            </div>
          )}
        </div>
        <button
          type="button"
          onClick={() => setCollapsed((c) => !c)}
          className="hidden lg:inline-flex rounded p-1 text-slate-400 hover:bg-[#14243A] hover:text-white"
          aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
        >
          <MenuIcon className="w-4 h-4" />
        </button>
      </div>

      <nav className="flex-1 overflow-y-auto px-2.5 py-4 space-y-5" aria-label="Main navigation">
        {visibleGroups.map((group) => (
          <div key={group.title}>
            {!collapsed && (
              <div className="px-2.5 pb-1.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                {group.title}
              </div>
            )}
            <div className="space-y-0.5">
              {group.items.map((item) => {
                const active = item.matchPages.includes(currentRoute.page);
                return (
                  <button
                    key={item.label}
                    type="button"
                    onClick={() => {
                      onNavigate(item.route);
                      setMobileOpen(false);
                    }}
                    className={`w-full flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-xs font-medium transition ${
                      active
                        ? 'bg-[#2563EB] text-white shadow-xs'
                        : 'text-slate-300 hover:bg-[#14243A] hover:text-white'
                    }`}
                    title={collapsed ? item.label : undefined}
                  >
                    {item.icon}
                    {!collapsed && <span className="truncate">{item.label}</span>}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </nav>

      <div className="border-t border-[#233A55]/70 p-2.5">
        <button
          type="button"
          onClick={() => {
            onNavigate({ page: 'profile' });
            setMobileOpen(false);
          }}
          className={`w-full flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-xs font-medium transition ${
            currentRoute.page === 'profile'
              ? 'bg-[#2563EB] text-white'
              : 'text-slate-300 hover:bg-[#14243A] hover:text-white'
          }`}
        >
          <UserCircleIcon className="w-4 h-4 shrink-0" />
          {!collapsed && <span className="truncate">Profile &amp; Security</span>}
        </button>
      </div>
    </div>
  );

  return (
    <div className="min-h-screen flex bg-[#F5F7FA] text-[#172033]">
      {/* Desktop sidebar */}
      <aside
        className={`hidden lg:block shrink-0 transition-all duration-150 ${
          collapsed ? 'w-16' : 'w-64'
        }`}
      >
        <div className="sticky top-0 h-screen">{sidebarContent}</div>
      </aside>

      {/* Mobile drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-40 flex lg:hidden">
          <div
            className="fixed inset-0 bg-[#0B1728]/60"
            onClick={() => setMobileOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-50 w-64 h-full">{sidebarContent}</aside>
        </div>
      )}

      {/* Main content */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="sticky top-0 z-20 flex h-16 items-center justify-between gap-4 border-b border-[#E2E8F0] bg-white px-4 md:px-6">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              className="lg:hidden rounded-lg border border-[#E2E8F0] p-1.5 text-[#14243A] hover:bg-slate-50"
              aria-label="Open navigation menu"
            >
              <MenuIcon className="w-5 h-5" />
            </button>
            <div className="flex items-center gap-2 text-xs text-[#64748B] truncate">
              <span className="font-semibold text-[#14243A]">FDR Governance</span>
              <span>/</span>
              <span className="truncate font-medium text-[#172033]">{breadcrumb}</span>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <div className="hidden sm:block text-right">
              <div className="text-xs font-semibold text-[#172033]">{principal.email}</div>
              <div className="text-[11px] font-medium text-[#0369A1]">{roles.join(' • ')}</div>
            </div>
            <button
              type="button"
              onClick={onLogout}
              className="whitespace-nowrap shrink-0 rounded-lg border border-[#E2E8F0] bg-white px-3 py-1.5 text-xs font-semibold text-[#14243A] hover:bg-slate-50"
            >
              Sign Out
            </button>
          </div>
        </header>

        <main className="flex-1 p-4 md:p-6 max-w-7xl w-full mx-auto">{children}</main>
      </div>
    </div>
  );
};
