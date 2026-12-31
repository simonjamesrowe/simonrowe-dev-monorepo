import { useAuth0 } from '@auth0/auth0-react';
import {
  BookUser,
  LayoutDashboard,
  Calendar,
  MessageSquare,
  PoundSterling,
  FileText,
  GraduationCap,
  NotebookPen,
  Settings,
} from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import { useEffect, useSyncExternalStore } from 'react';
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';

import {
  AuthCallback,
  ProtectedRoute,
  OnboardingGuard,
  IdleTimeoutWarning,
  PasskeyGate,
  RequirePermission,
} from './components/auth';
import { UpdateNotification, OfflineIndicator, InstallPrompt } from './components/pwa';
import type { NavigationItem } from './components/shell';
import { ShellWithBadges } from './components/shell';
import { useApiClient, useAssistantConfig, useCurrentUser } from './hooks/api';
import { useIdleTimeout } from './hooks/useIdleTimeout';
import { initDB, initSync } from './lib/pwa';
import { watchForUpdates } from './lib/pwa/appUpdate';
import { clearIdleActivity } from './lib/auth/idleActivity';
import { forgetPasskeyOnDevice } from './lib/passkey/device';
import { lockApp, PASSKEY_STATUS_KEY, relockApp } from './lib/passkey/lock';
import { fetchPasskeyStatus } from './lib/passkey/passkeyApi';
import { getUnlockToken, subscribeUnlock } from './lib/passkey/unlock';
import AcceptInvitePage from './pages/AcceptInvitePage';
import CalendarPage from './pages/CalendarPage';
import ConcernsPage from './pages/ConcernsPage';
import ContactsPage from './pages/ContactsPage';
import DashboardPage from './pages/DashboardPage';
import DocumentsPage from './pages/DocumentsPage';
import ExpensesPage from './pages/ExpensesPage';
import HelpPage from './pages/HelpPage';
import LearningPage from './pages/LearningPage';
import LoginPage from './pages/LoginPage';
import MessagesPage from './pages/MessagesPage';
import OnboardingPage from './pages/OnboardingPage';
import SettingsPage from './pages/SettingsPage';
import StatementsPage from './pages/StatementsPage';

const App = () => {
  const location = useLocation();
  const navigate = useNavigate();

  // Initialize PWA features
  useEffect(() => {
    // Initialize IndexedDB
    initDB().catch((error) => {
      console.error('Failed to initialize IndexedDB:', error);
    });

    // Initialize background sync
    initSync();

    // From the start, not once signed in: an update can take over while the lock is showing.
    return watchForUpdates();
  }, []);

  const { user: authUser, logout, isAuthenticated } = useAuth0();
  useApiClient();
  // A passkey sign-in is a session of its own, with no Auth0 session behind it.
  const unlocked = useSyncExternalStore(subscribeUnlock, getUnlockToken) !== null;
  const signedIn = isAuthenticated || unlocked;
  // Signed in with a passkey alone there is no Auth0 profile, so the name comes from CoParent.
  const me = useCurrentUser(unlocked && !authUser);

  const user = authUser
    ? {
        name: authUser.name || authUser.email || 'Parent',
        avatarUrl: authUser.picture,
      }
    : me.data
      ? { name: me.data.profiles[0]?.fullName || me.data.email || 'Parent' }
      : undefined;

  const handleLogout = () => {
    lockApp();
    forgetPasskeyOnDevice();
    clearIdleActivity();
    if (isAuthenticated) {
      logout({ logoutParams: { returnTo: window.location.origin } });
    } else {
      window.location.assign('/login');
    }
  };

  // An app opened with a passkey locks when it is left idle; only one with the lock switched off
  // signs out. While locked, or until the server has said whether there is a lock, there is
  // nothing to time out. Guessing "no lock" in that moment signed people out as they unlocked.
  const passkeyStatus = useQuery({
    queryKey: PASSKEY_STATUS_KEY,
    queryFn: fetchPasskeyStatus,
    enabled: signedIn,
    staleTime: Infinity,
  });
  const open = unlocked || (isAuthenticated && passkeyStatus.data?.required === false);
  const handleIdleTimeout = unlocked ? relockApp : handleLogout;
  // Only once open: the server refuses it while CoParent is locked.
  const assistantConfig = useAssistantConfig(open);

  const configuredTimeoutMinutes = Number(import.meta.env.VITE_IDLE_TIMEOUT_MINUTES);
  const idleTimeoutMinutes = Number.isFinite(configuredTimeoutMinutes)
    ? Math.max(1, configuredTimeoutMinutes)
    : 30;
  const idleTimeoutMs = idleTimeoutMinutes * 60 * 1000;
  const warningTimeMs = 60 * 1000;
  const showIdleCountdown =
    import.meta.env.DEV || import.meta.env.VITE_IDLE_TIMEOUT_SHOW_COUNTDOWN === 'true';

  const { showWarning, remainingSeconds, resetTimer } = useIdleTimeout({
    timeout: idleTimeoutMs,
    warningTime: warningTimeMs,
    onTimeout: handleIdleTimeout,
    enabled: open,
  });

  const handleNavigate = (href: string) => {
    navigate(href);
  };

  const navigationItems: NavigationItem[] = [
    {
      label: 'Dashboard',
      href: '/dashboard',
      icon: <LayoutDashboard className="h-5 w-5" />,
      isActive: location.pathname === '/dashboard' || location.pathname === '/',
    },
    {
      label: 'Calendar',
      href: '/calendar',
      icon: <Calendar className="h-5 w-5" />,
      isActive: location.pathname === '/calendar',
      permission: 'CALENDAR_READ',
    },
    {
      label: 'Messages',
      href: '/messages',
      icon: <MessageSquare className="h-5 w-5" />,
      isActive: location.pathname === '/messages',
      permission: 'MESSAGES',
    },
    {
      label: 'Expenses',
      href: '/expenses',
      icon: <PoundSterling className="h-5 w-5" />,
      isActive: location.pathname.startsWith('/expenses'),
      permission: 'EXPENSES',
    },
    {
      label: 'Documents',
      href: '/documents',
      icon: <FileText className="h-5 w-5" />,
      isActive: location.pathname === '/documents',
      permission: 'DOCUMENTS_READ_SHARED',
    },
    {
      label: 'Learning',
      href: '/learning',
      icon: <GraduationCap className="h-5 w-5" />,
      isActive: location.pathname === '/learning',
      permission: 'LEARNING',
    },
    {
      label: 'Contacts',
      href: '/contacts',
      icon: <BookUser className="h-5 w-5" />,
      isActive: location.pathname === '/contacts',
      permission: 'CONTACTS_READ',
    },
    {
      // Private to the parent who writes it; the other parent never sees this page's contents.
      label: 'Concerns',
      href: '/concerns',
      icon: <NotebookPen className="h-5 w-5" />,
      isActive: location.pathname === '/concerns',
      permission: 'CONCERNS',
    },
    {
      label: 'Settings',
      href: '/settings',
      icon: <Settings className="h-5 w-5" />,
      isActive: location.pathname === '/settings' || location.pathname.startsWith('/settings/'),
    },
  ];

  return (
    <>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/auth/callback" element={<AuthCallback />} />
        {/* Outside the lock: a person joins first and adds Face ID after (see AcceptInvitePage). */}
        <Route path="/invitations/accept" element={<AcceptInvitePage />} />
        {/* Public: whoever needs help joining has no account yet. */}
        <Route path="/help" element={<HelpPage />} />
        <Route
          path="/*"
          element={
            <ProtectedRoute>
              <PasskeyGate>
                <OnboardingGuard>
                  <ShellWithBadges
                    navigationItems={navigationItems}
                    user={user}
                    onNavigate={handleNavigate}
                    onLogout={handleLogout}
                    showIdleCountdown={showIdleCountdown}
                    idleCountdownSeconds={remainingSeconds}
                    idleLocks={unlocked}
                    assistantEnabled={assistantConfig.data?.enabled}
                  >
                    <Routes>
                      <Route path="/" element={<DashboardPage />} />
                      <Route path="/dashboard" element={<DashboardPage />} />
                      {/* A page the member may not open sends them to the dashboard. */}
                      <Route
                        path="/calendar"
                        element={<RequirePermission permission="CALENDAR_READ"><CalendarPage /></RequirePermission>}
                      />
                      <Route
                        path="/messages"
                        element={<RequirePermission permission="MESSAGES"><MessagesPage /></RequirePermission>}
                      />
                      <Route
                        path="/expenses"
                        element={<RequirePermission permission="EXPENSES"><ExpensesPage /></RequirePermission>}
                      />
                      <Route
                        path="/expenses/statements"
                        element={<RequirePermission permission="STATEMENTS"><StatementsPage /></RequirePermission>}
                      />
                      <Route
                        path="/documents"
                        element={
                          <RequirePermission permission="DOCUMENTS_READ_SHARED"><DocumentsPage /></RequirePermission>
                        }
                      />
                      <Route
                        path="/learning"
                        element={<RequirePermission permission="LEARNING"><LearningPage /></RequirePermission>}
                      />
                      <Route
                        path="/contacts"
                        element={<RequirePermission permission="CONTACTS_READ"><ContactsPage /></RequirePermission>}
                      />
                      <Route
                        path="/concerns"
                        element={<RequirePermission permission="CONCERNS"><ConcernsPage /></RequirePermission>}
                      />
                      <Route path="/settings/*" element={<SettingsPage />} />
                      <Route
                        path="/onboarding"
                        element={
                          <RequirePermission permission="ONBOARDING" allowWithoutFamily>
                            <OnboardingPage />
                          </RequirePermission>
                        }
                      />
                      {/* Family setup moved into Settings. Old links (`?childId=` opens a child's
                          editor) still land on the same thing. */}
                      <Route
                        path="/family-setup"
                        element={<Navigate to={{ pathname: '/settings/children', search: location.search }} replace />}
                      />
                      {/* An address with no page used to show the menu around nothing. */}
                      <Route path="*" element={<Navigate to="/dashboard" replace />} />
                    </Routes>
                  </ShellWithBadges>
                </OnboardingGuard>
              </PasskeyGate>
            </ProtectedRoute>
          }
        />
      </Routes>

      {signedIn && (
        <>
          <UpdateNotification />
          <OfflineIndicator />
          <InstallPrompt />
          <IdleTimeoutWarning
            isOpen={showWarning}
            remainingSeconds={remainingSeconds}
            onStayLoggedIn={resetTimer}
            onLogout={handleIdleTimeout}
            locks={unlocked}
          />
        </>
      )}
    </>
  );
};

export default App;
