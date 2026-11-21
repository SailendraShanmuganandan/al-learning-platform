import { useState, useEffect } from 'react';
import {
  getAdminUsers,
  getAdminUser,
  updateAdminUserStatus,
  updateAdminUserRole,
  type AdminUserSummary,
  type AdminUserDetail,
  type UserRole,
  type AccountStatus,
} from '../../../api/adminUserApi';
import type { PageResponse } from '../../../api/classApi';
import { useAuth } from '../../../contexts/AuthContext';
import {
  Users,
  Search,
  Filter,
  Loader2,
  Shield,
  User as UserIcon,
  CheckCircle2,
  AlertCircle,
  X,
  ChevronLeft,
  ChevronRight,
  UserCheck,
  UserX,
  ShieldAlert,
  ShieldCheck,
  ShoppingBag,
  GraduationCap,
  Calendar,
  Phone,
  Mail,
  Activity,
  AlertTriangle,
  RefreshCw,
} from 'lucide-react';

export default function AdminUsersPage() {
  const { user: currentAdmin } = useAuth();

  const [pageData, setPageData] = useState<PageResponse<AdminUserSummary>>({
    content: [],
    totalElements: 0,
    totalPages: 0,
    size: 15,
    number: 0,
    first: true,
    last: true,
  });

  const [currentPage, setCurrentPage] = useState(0);
  const [searchQuery, setSearchQuery] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState<UserRole | ''>('');
  const [statusFilter, setStatusFilter] = useState<AccountStatus | ''>('');
  const [verifiedFilter, setVerifiedFilter] = useState<'' | 'true' | 'false'>('');

  const [loading, setLoading] = useState(true);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // Detail Modal / Drawer state
  const [selectedUser, setSelectedUser] = useState<AdminUserDetail | null>(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  // Confirm Dialog state
  const [confirmDialog, setConfirmDialog] = useState<{
    isOpen: boolean;
    title: string;
    description: string;
    confirmText: string;
    variant: 'danger' | 'warning' | 'primary';
    onConfirm: () => Promise<void>;
  }>({
    isOpen: false,
    title: '',
    description: '',
    confirmText: '',
    variant: 'primary',
    onConfirm: async () => {},
  });
  const [submittingAction, setSubmittingAction] = useState(false);

  // Debounce search
  useEffect(() => {
    const timer = setTimeout(() => {
      setDebouncedSearch(searchQuery);
      setCurrentPage(0);
    }, 350);
    return () => clearTimeout(timer);
  }, [searchQuery]);

  useEffect(() => {
    loadUsers(currentPage, debouncedSearch, roleFilter, statusFilter, verifiedFilter);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [currentPage, debouncedSearch, roleFilter, statusFilter, verifiedFilter]);

  async function loadUsers(
    page: number = currentPage,
    search: string = debouncedSearch,
    role: UserRole | '' = roleFilter,
    status: AccountStatus | '' = statusFilter,
    verified: '' | 'true' | 'false' = verifiedFilter
  ) {
    setLoading(true);
    setActionError(null);
    try {
      const data = await getAdminUsers({
        page,
        size: 15,
        search: search || undefined,
        role: role || undefined,
        status: status || undefined,
        emailVerified: verified === '' ? undefined : verified === 'true',
      });
      setPageData(data);
    } catch (err: unknown) {
      const errorObj = err as { message?: string };
      setActionError(errorObj.message || 'Failed to load users');
    } finally {
      setLoading(false);
    }
  }

  async function handleOpenDetail(userId: number) {
    setLoadingDetail(true);
    setActionError(null);
    try {
      const detail = await getAdminUser(userId);
      setSelectedUser(detail);
    } catch (err: unknown) {
      const errorObj = err as { message?: string };
      setActionError(errorObj.message || 'Failed to load user details');
    } finally {
      setLoadingDetail(false);
    }
  }

  function promptStatusChange(user: AdminUserSummary | AdminUserDetail, newStatus: 'ACTIVE' | 'SUSPENDED') {
    const isSuspending = newStatus === 'SUSPENDED';

    if (currentAdmin && currentAdmin.userId === user.userId && isSuspending) {
      setActionError('You cannot suspend your own administrative account.');
      return;
    }

    setConfirmDialog({
      isOpen: true,
      title: isSuspending ? 'Suspend User Account' : 'Reactivate User Account',
      description: isSuspending
        ? `Are you sure you want to suspend "${user.fullName}" (${user.email})? The user will immediately be blocked from signing in and accessing any platform features.`
        : `Are you sure you want to reactivate "${user.fullName}" (${user.email})? The user will regain full access to their account.`,
      confirmText: isSuspending ? 'Suspend Account' : 'Reactivate Account',
      variant: isSuspending ? 'danger' : 'primary',
      onConfirm: async () => {
        setSubmittingAction(true);
        setActionError(null);
        try {
          const updated = await updateAdminUserStatus(user.userId, newStatus);
          setActionSuccess(`User account status updated to ${newStatus}.`);
          if (selectedUser && selectedUser.userId === user.userId) {
            setSelectedUser(updated);
          }
          await loadUsers(currentPage, debouncedSearch, roleFilter, statusFilter, verifiedFilter);
          setConfirmDialog(prev => ({ ...prev, isOpen: false }));
        } catch (err: unknown) {
          const errorObj = err as { message?: string };
          setActionError(errorObj.message || 'Failed to update user status.');
        } finally {
          setSubmittingAction(false);
        }
      },
    });
  }

  function promptRoleChange(user: AdminUserSummary | AdminUserDetail, newRole: 'STUDENT' | 'ADMIN') {
    const isPromoting = newRole === 'ADMIN';

    if (currentAdmin && currentAdmin.userId === user.userId) {
      setActionError('You cannot change your own administrative role.');
      return;
    }

    setConfirmDialog({
      isOpen: true,
      title: isPromoting ? 'Promote to Administrator' : 'Demote to Student',
      description: isPromoting
        ? `Are you sure you want to promote "${user.fullName}" (${user.email}) to Administrator? They will be granted full access to the administration dashboard and platform management.`
        : `Are you sure you want to demote "${user.fullName}" (${user.email}) to Student? Their administrator privileges will be permanently revoked.`,
      confirmText: isPromoting ? 'Grant Admin Privileges' : 'Demote to Student',
      variant: isPromoting ? 'warning' : 'danger',
      onConfirm: async () => {
        setSubmittingAction(true);
        setActionError(null);
        try {
          const updated = await updateAdminUserRole(user.userId, newRole);
          setActionSuccess(`User role successfully changed to ${newRole}.`);
          if (selectedUser && selectedUser.userId === user.userId) {
            setSelectedUser(updated);
          }
          await loadUsers(currentPage, debouncedSearch, roleFilter, statusFilter, verifiedFilter);
          setConfirmDialog(prev => ({ ...prev, isOpen: false }));
        } catch (err: unknown) {
          const errorObj = err as { message?: string };
          setActionError(errorObj.message || 'Failed to update user role.');
        } finally {
          setSubmittingAction(false);
        }
      },
    });
  }

  function formatDate(isoString: string | null | undefined): string {
    if (!isoString) return 'Never';
    try {
      const date = new Date(isoString);
      return date.toLocaleDateString('en-US', {
        year: 'numeric',
        month: 'short',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return isoString;
    }
  }

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-3">
            <h1 className="text-2xl font-bold tracking-tight text-foreground">Users</h1>
            <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold bg-primary/10 text-primary">
              {pageData.totalElements} Total
            </span>
          </div>
          <p className="text-sm text-muted-foreground mt-1">
            Search, inspect, and manage student and administrator accounts, roles, and access statuses.
          </p>
        </div>

        <button
          type="button"
          onClick={() => loadUsers(currentPage, debouncedSearch, roleFilter, statusFilter, verifiedFilter)}
          disabled={loading}
          className="inline-flex items-center gap-2 px-3.5 py-2 text-xs font-medium rounded-lg border border-border bg-card hover:bg-muted text-foreground transition disabled:opacity-50"
        >
          <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Notifications */}
      {actionError && (
        <div className="flex items-start gap-3 p-4 rounded-xl bg-destructive/10 border border-destructive/20 text-destructive text-sm animate-in fade-in">
          <AlertCircle size={18} className="shrink-0 mt-0.5" />
          <div className="flex-1">{actionError}</div>
          <button
            type="button"
            onClick={() => setActionError(null)}
            className="text-destructive/70 hover:text-destructive transition"
          >
            <X size={16} />
          </button>
        </div>
      )}

      {actionSuccess && (
        <div className="flex items-start gap-3 p-4 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-600 dark:text-emerald-400 text-sm animate-in fade-in">
          <CheckCircle2 size={18} className="shrink-0 mt-0.5" />
          <div className="flex-1">{actionSuccess}</div>
          <button
            type="button"
            onClick={() => setActionSuccess(null)}
            className="text-emerald-600/70 hover:text-emerald-600 transition"
          >
            <X size={16} />
          </button>
        </div>
      )}

      {/* Search and Filters Bar */}
      <div className="p-4 rounded-xl border border-border bg-card space-y-3">
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
          {/* Search Input */}
          <div className="relative">
            <Search size={16} className="absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              type="text"
              value={searchQuery}
              onChange={e => setSearchQuery(e.target.value)}
              placeholder="Search by name or email..."
              className="w-full pl-9 pr-3 py-2 text-sm rounded-lg border border-border bg-background text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition"
            />
          </div>

          {/* Role Filter */}
          <div className="relative">
            <select
              value={roleFilter}
              onChange={e => {
                setRoleFilter(e.target.value as UserRole | '');
                setCurrentPage(0);
              }}
              className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-background text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition appearance-none cursor-pointer"
            >
              <option value="">All Roles</option>
              <option value="STUDENT">Students Only</option>
              <option value="ADMIN">Administrators Only</option>
            </select>
            <Filter size={14} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground pointer-events-none" />
          </div>

          {/* Status Filter */}
          <div className="relative">
            <select
              value={statusFilter}
              onChange={e => {
                setStatusFilter(e.target.value as AccountStatus | '');
                setCurrentPage(0);
              }}
              className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-background text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition appearance-none cursor-pointer"
            >
              <option value="">All Account Statuses</option>
              <option value="ACTIVE">Active Accounts</option>
              <option value="SUSPENDED">Suspended Accounts</option>
              <option value="DELETED">Deleted Accounts</option>
            </select>
            <Filter size={14} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground pointer-events-none" />
          </div>

          {/* Email Verification Filter */}
          <div className="relative">
            <select
              value={verifiedFilter}
              onChange={e => {
                setVerifiedFilter(e.target.value as '' | 'true' | 'false');
                setCurrentPage(0);
              }}
              className="w-full px-3 py-2 text-sm rounded-lg border border-border bg-background text-foreground focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary transition appearance-none cursor-pointer"
            >
              <option value="">All Verification States</option>
              <option value="true">Verified Emails</option>
              <option value="false">Unverified Emails</option>
            </select>
            <Filter size={14} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground pointer-events-none" />
          </div>
        </div>
      </div>

      {/* Users Table */}
      <div className="rounded-xl border border-border bg-card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-muted/50 border-b border-border text-xs uppercase text-muted-foreground font-semibold">
              <tr>
                <th className="px-4 py-3">User</th>
                <th className="px-4 py-3">Role</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Email Verified</th>
                <th className="px-4 py-3">Joined Date</th>
                <th className="px-4 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {loading ? (
                <tr>
                  <td colSpan={6} className="px-4 py-12 text-center text-muted-foreground">
                    <Loader2 size={24} className="animate-spin mx-auto mb-2 text-primary" />
                    <span>Loading users...</span>
                  </td>
                </tr>
              ) : pageData.content.length === 0 ? (
                <tr>
                  <td colSpan={6} className="px-4 py-12 text-center text-muted-foreground">
                    <Users size={32} className="mx-auto mb-2 opacity-40" />
                    <p className="font-medium text-foreground">No users match the criteria</p>
                    <p className="text-xs text-muted-foreground mt-1">Try clearing search or filters.</p>
                  </td>
                </tr>
              ) : (
                pageData.content.map(u => {
                  const isSelf = Boolean(currentAdmin?.userId && currentAdmin.userId === u.userId);

                  return (
                    <tr key={u.userId} className="hover:bg-muted/30 transition">
                      {/* Name & Email */}
                      <td className="px-4 py-3.5">
                        <div className="flex items-center gap-3">
                          <div className="w-8 h-8 rounded-full bg-primary/10 text-primary flex items-center justify-center font-bold text-xs uppercase shrink-0">
                            {u.fullName ? u.fullName.charAt(0) : 'U'}
                          </div>
                          <div>
                            <div className="font-medium text-foreground flex items-center gap-2">
                              <span>{u.fullName}</span>
                              {isSelf && (
                                <span className="text-[10px] bg-primary/10 text-primary font-semibold px-1.5 py-0.5 rounded">
                                  You
                                </span>
                              )}
                            </div>
                            <div className="text-xs text-muted-foreground flex items-center gap-1.5">
                              <span>{u.email}</span>
                              {u.phone && <span>• {u.phone}</span>}
                            </div>
                          </div>
                        </div>
                      </td>

                      {/* Role Badge */}
                      <td className="px-4 py-3.5">
                        {u.role === 'ADMIN' ? (
                          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-purple-500/10 text-purple-600 dark:text-purple-400 border border-purple-500/20">
                            <Shield size={12} />
                            ADMIN
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-blue-500/10 text-blue-600 dark:text-blue-400 border border-blue-500/20">
                            <UserIcon size={12} />
                            STUDENT
                          </span>
                        )}
                      </td>

                      {/* Status Badge */}
                      <td className="px-4 py-3.5">
                        {u.accountStatus === 'ACTIVE' && (
                          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20">
                            <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                            Active
                          </span>
                        )}
                        {u.accountStatus === 'SUSPENDED' && (
                          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-amber-500/10 text-amber-600 dark:text-amber-400 border border-amber-500/20">
                            <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />
                            Suspended
                          </span>
                        )}
                        {u.accountStatus === 'DELETED' && (
                          <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-medium bg-muted text-muted-foreground border border-border">
                            <span className="w-1.5 h-1.5 rounded-full bg-muted-foreground" />
                            Deleted
                          </span>
                        )}
                      </td>

                      {/* Email Verified Badge */}
                      <td className="px-4 py-3.5">
                        {u.emailVerified ? (
                          <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-600 dark:text-emerald-400">
                            <CheckCircle2 size={14} />
                            Verified
                          </span>
                        ) : (
                          <span className="inline-flex items-center gap-1 text-xs font-medium text-amber-600 dark:text-amber-400">
                            <AlertCircle size={14} />
                            Unverified
                          </span>
                        )}
                      </td>

                      {/* Registration Date */}
                      <td className="px-4 py-3.5 text-xs text-muted-foreground">
                        {formatDate(u.createdAt)}
                      </td>

                      {/* Actions */}
                      <td className="px-4 py-3.5 text-right">
                        <div className="flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => handleOpenDetail(u.userId)}
                            className="px-2.5 py-1 text-xs font-medium rounded-lg border border-border bg-card hover:bg-muted text-foreground transition"
                          >
                            Details
                          </button>

                          {/* Quick Suspend / Activate button */}
                          {u.accountStatus === 'ACTIVE' ? (
                            <button
                              type="button"
                              disabled={isSelf}
                              onClick={() => promptStatusChange(u, 'SUSPENDED')}
                              title={isSelf ? 'Cannot suspend yourself' : 'Suspend user'}
                              className="px-2.5 py-1 text-xs font-medium rounded-lg border border-destructive/20 text-destructive hover:bg-destructive/10 transition disabled:opacity-40 disabled:cursor-not-allowed"
                            >
                              Suspend
                            </button>
                          ) : u.accountStatus === 'SUSPENDED' ? (
                            <button
                              type="button"
                              onClick={() => promptStatusChange(u, 'ACTIVE')}
                              title="Reactivate user"
                              className="px-2.5 py-1 text-xs font-medium rounded-lg border border-emerald-500/20 text-emerald-600 hover:bg-emerald-500/10 transition"
                            >
                              Activate
                            </button>
                          ) : null}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination Controls */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-3 px-4 py-3 border-t border-border text-xs text-muted-foreground bg-muted/20">
          <div>
            Showing{' '}
            <span className="font-semibold text-foreground">
              {pageData.totalElements === 0 ? 0 : currentPage * pageData.size + 1}
            </span>{' '}
            to{' '}
            <span className="font-semibold text-foreground">
              {Math.min((currentPage + 1) * pageData.size, pageData.totalElements)}
            </span>{' '}
            of <span className="font-semibold text-foreground">{pageData.totalElements}</span> users
          </div>

          <div className="flex items-center gap-1.5">
            <button
              type="button"
              disabled={currentPage <= 0 || loading}
              onClick={() => setCurrentPage(p => Math.max(0, p - 1))}
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-border bg-card hover:bg-muted text-foreground transition disabled:opacity-40 disabled:cursor-not-allowed"
            >
              <ChevronLeft size={14} />
              <span>Previous</span>
            </button>

            <span className="px-2">
              Page {pageData.totalPages === 0 ? 0 : currentPage + 1} of {pageData.totalPages}
            </span>

            <button
              type="button"
              disabled={currentPage + 1 >= pageData.totalPages || loading}
              onClick={() => setCurrentPage(p => p + 1)}
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-border bg-card hover:bg-muted text-foreground transition disabled:opacity-40 disabled:cursor-not-allowed"
            >
              <span>Next</span>
              <ChevronRight size={14} />
            </button>
          </div>
        </div>
      </div>

      {/* User Detail Drawer / Modal */}
      {(selectedUser || loadingDetail) && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4 animate-in fade-in">
          <div className="relative w-full max-w-xl max-h-[90vh] overflow-y-auto rounded-2xl border border-border bg-card shadow-2xl p-6 space-y-6">
            {/* Header */}
            <div className="flex items-start justify-between gap-4 border-b border-border pb-4">
              <div>
                <h2 className="text-lg font-bold text-foreground flex items-center gap-2">
                  <span>User Details</span>
                  {selectedUser && (
                    <span className="text-xs px-2 py-0.5 rounded font-mono bg-muted text-muted-foreground">
                      ID #{selectedUser.userId}
                    </span>
                  )}
                </h2>
                <p className="text-xs text-muted-foreground mt-0.5">
                  Complete user profile, learning milestones, and management actions.
                </p>
              </div>

              <button
                type="button"
                onClick={() => setSelectedUser(null)}
                className="p-1 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition"
              >
                <X size={18} />
              </button>
            </div>

            {loadingDetail ? (
              <div className="py-16 text-center text-muted-foreground">
                <Loader2 size={28} className="animate-spin mx-auto mb-2 text-primary" />
                <span>Loading profile details...</span>
              </div>
            ) : selectedUser ? (
              <div className="space-y-6">
                {/* Profile Card */}
                <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-4 rounded-xl border border-border bg-muted/30">
                  <div className="flex items-center gap-3.5">
                    <div className="w-12 h-12 rounded-full bg-primary/10 text-primary flex items-center justify-center font-bold text-base uppercase shrink-0">
                      {selectedUser.fullName ? selectedUser.fullName.charAt(0) : 'U'}
                    </div>
                    <div>
                      <h3 className="font-bold text-base text-foreground">{selectedUser.fullName}</h3>
                      <div className="text-xs text-muted-foreground flex flex-col gap-0.5 mt-0.5">
                        <span className="flex items-center gap-1.5">
                          <Mail size={12} /> {selectedUser.email}
                        </span>
                        {selectedUser.phone && (
                          <span className="flex items-center gap-1.5">
                            <Phone size={12} /> {selectedUser.phone}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    {selectedUser.role === 'ADMIN' ? (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-semibold bg-purple-500/10 text-purple-600 dark:text-purple-400 border border-purple-500/20">
                        <Shield size={12} /> ADMIN
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-semibold bg-blue-500/10 text-blue-600 dark:text-blue-400 border border-blue-500/20">
                        <UserIcon size={12} /> STUDENT
                      </span>
                    )}

                    {selectedUser.accountStatus === 'ACTIVE' && (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-medium bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20">
                        Active
                      </span>
                    )}
                    {selectedUser.accountStatus === 'SUSPENDED' && (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-medium bg-amber-500/10 text-amber-600 dark:text-amber-400 border border-amber-500/20">
                        Suspended
                      </span>
                    )}
                    {selectedUser.accountStatus === 'DELETED' && (
                      <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-full text-xs font-medium bg-muted text-muted-foreground border border-border">
                        Deleted
                      </span>
                    )}
                  </div>
                </div>

                {/* Stat Grid */}
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div className="p-3.5 rounded-xl border border-border bg-card">
                    <div className="flex items-center gap-2 text-muted-foreground text-xs font-medium mb-1">
                      <ShoppingBag size={14} className="text-primary" />
                      <span>Total Orders</span>
                    </div>
                    <div className="text-xl font-bold text-foreground">
                      {selectedUser.orderCount}
                    </div>
                  </div>

                  <div className="p-3.5 rounded-xl border border-border bg-card">
                    <div className="flex items-center gap-2 text-muted-foreground text-xs font-medium mb-1">
                      <GraduationCap size={14} className="text-indigo-500" />
                      <span>Class Registrations</span>
                    </div>
                    <div className="text-xl font-bold text-foreground">
                      {selectedUser.classRegistrationCount}
                    </div>
                  </div>

                  <div className="p-3.5 rounded-xl border border-border bg-card">
                    <div className="flex items-center gap-2 text-muted-foreground text-xs font-medium mb-1">
                      <Calendar size={14} className="text-emerald-500" />
                      <span>Registered On</span>
                    </div>
                    <div className="text-xs font-semibold text-foreground">
                      {formatDate(selectedUser.createdAt)}
                    </div>
                  </div>
                </div>

                {/* Last Learning Activity */}
                <div className="p-4 rounded-xl border border-border bg-muted/20 space-y-2">
                  <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
                    <Activity size={14} className="text-primary" />
                    <span>Last Learning Activity</span>
                  </div>
                  {selectedUser.lastLearningActivityAt ? (
                    <div className="flex items-center justify-between text-xs">
                      <span className="text-muted-foreground">
                        Type: <strong className="text-foreground">{selectedUser.lastLearningActivityType?.replace('_', ' ') || 'Activity'}</strong>
                      </span>
                      <span className="font-medium text-foreground">
                        {formatDate(selectedUser.lastLearningActivityAt)}
                      </span>
                    </div>
                  ) : (
                    <p className="text-xs text-muted-foreground italic">
                      No learning activity recorded yet (no quizzes, study sessions, or diagnostic assessments taken).
                    </p>
                  )}
                </div>

                {/* Actions Section */}
                <div className="space-y-3 border-t border-border pt-4">
                  <h4 className="text-xs uppercase tracking-wider font-semibold text-muted-foreground">
                    Administrative Actions
                  </h4>

                  <div className="flex flex-wrap gap-2.5">
                    {/* Status Management */}
                    {selectedUser.accountStatus === 'ACTIVE' ? (
                      <button
                        type="button"
                        disabled={Boolean(currentAdmin?.userId && currentAdmin.userId === selectedUser.userId)}
                        onClick={() => promptStatusChange(selectedUser, 'SUSPENDED')}
                        className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold bg-destructive/10 text-destructive hover:bg-destructive/20 border border-destructive/20 transition disabled:opacity-40 disabled:cursor-not-allowed"
                      >
                        <UserX size={14} />
                        <span>Suspend Account</span>
                      </button>
                    ) : selectedUser.accountStatus === 'SUSPENDED' ? (
                      <button
                        type="button"
                        onClick={() => promptStatusChange(selectedUser, 'ACTIVE')}
                        className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 hover:bg-emerald-500/20 border border-emerald-500/20 transition"
                      >
                        <UserCheck size={14} />
                        <span>Reactivate Account</span>
                      </button>
                    ) : null}

                    {/* Role Management */}
                    {selectedUser.role === 'STUDENT' ? (
                      <button
                        type="button"
                        disabled={Boolean(currentAdmin?.userId && currentAdmin.userId === selectedUser.userId)}
                        onClick={() => promptRoleChange(selectedUser, 'ADMIN')}
                        className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold bg-purple-500/10 text-purple-600 dark:text-purple-400 hover:bg-purple-500/20 border border-purple-500/20 transition disabled:opacity-40 disabled:cursor-not-allowed"
                      >
                        <ShieldCheck size={14} />
                        <span>Promote to Admin</span>
                      </button>
                    ) : (
                      <button
                        type="button"
                        disabled={Boolean(currentAdmin?.userId && currentAdmin.userId === selectedUser.userId)}
                        onClick={() => promptRoleChange(selectedUser, 'STUDENT')}
                        className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-semibold bg-amber-500/10 text-amber-600 dark:text-amber-400 hover:bg-amber-500/20 border border-amber-500/20 transition disabled:opacity-40 disabled:cursor-not-allowed"
                      >
                        <ShieldAlert size={14} />
                        <span>Demote to Student</span>
                      </button>
                    )}
                  </div>

                  {currentAdmin?.userId === selectedUser.userId && (
                    <p className="text-[11px] text-muted-foreground italic flex items-center gap-1">
                      <AlertTriangle size={12} className="text-amber-500" />
                      Self-actions: You cannot suspend yourself or modify your own role.
                    </p>
                  )}
                </div>
              </div>
            ) : null}
          </div>
        </div>
      )}

      {/* Confirmation Dialog */}
      {confirmDialog.isOpen && (
        <div className="fixed inset-0 z-60 bg-black/60 backdrop-blur-xs flex items-center justify-center p-4 animate-in fade-in">
          <div className="relative w-full max-w-md rounded-2xl border border-border bg-card shadow-2xl p-6 space-y-4">
            <div className="flex items-center gap-3 text-foreground">
              {confirmDialog.variant === 'danger' ? (
                <div className="w-10 h-10 rounded-full bg-destructive/10 text-destructive flex items-center justify-center shrink-0">
                  <AlertTriangle size={20} />
                </div>
              ) : confirmDialog.variant === 'warning' ? (
                <div className="w-10 h-10 rounded-full bg-amber-500/10 text-amber-500 flex items-center justify-center shrink-0">
                  <ShieldAlert size={20} />
                </div>
              ) : (
                <div className="w-10 h-10 rounded-full bg-primary/10 text-primary flex items-center justify-center shrink-0">
                  <CheckCircle2 size={20} />
                </div>
              )}
              <h3 className="font-bold text-base text-foreground">{confirmDialog.title}</h3>
            </div>

            <p className="text-xs text-muted-foreground leading-relaxed">
              {confirmDialog.description}
            </p>

            <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-border">
              <button
                type="button"
                disabled={submittingAction}
                onClick={() => setConfirmDialog(prev => ({ ...prev, isOpen: false }))}
                className="px-3.5 py-2 text-xs font-medium rounded-xl border border-border bg-card hover:bg-muted text-foreground transition"
              >
                Cancel
              </button>

              <button
                type="button"
                disabled={submittingAction}
                onClick={() => confirmDialog.onConfirm()}
                className={`inline-flex items-center gap-1.5 px-4 py-2 text-xs font-semibold rounded-xl text-white transition ${
                  confirmDialog.variant === 'danger'
                    ? 'bg-destructive hover:bg-destructive/90'
                    : confirmDialog.variant === 'warning'
                    ? 'bg-amber-600 hover:bg-amber-500'
                    : 'bg-primary hover:bg-primary/90'
                } disabled:opacity-50`}
              >
                {submittingAction && <Loader2 size={13} className="animate-spin" />}
                <span>{confirmDialog.confirmText}</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
