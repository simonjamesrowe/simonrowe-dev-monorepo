import { useAuth0 } from '@auth0/auth0-react';
import {
  BookUser,
  LayoutDashboard,
  Calendar,
  MessageSquare,
  PoundSterling,
  FileText,
  Settings,
} from 'lucide-react';
import { useEffect } from 'react';
import { Route, Routes, useLocation, useNavigate } from 'react-router-dom';

import {
  AuthCallback,
  ProtectedRoute,
  OnboardingGuard,
  IdleTimeoutWarning,
  RequirePermission,
} from './components/auth';
import { UpdateNotification, OfflineIndicator, InstallPrompt } from './components/pwa';
import type { NavigationItem } from './components/shell';
import { ShellWithBadges } from './components/shell';
import { useApiClient, useAssistantConfig } from './hooks/api';
import { useIdleTimeout } from './hooks/useIdleTimeout';
import { initDB, initSync } from './lib/pwa';
import { clearIdleActivity } from './lib/auth/idleActivity';
import AcceptInvitePage from './pages/AcceptInvitePage';
import CalendarPage from './pages/CalendarPage';
import ContactsPage from './pages/ContactsPage';
import DashboardPage from './pages/DashboardPage';
import DocumentsPage from './pages/DocumentsPage';
import ExpensesPage from './pages/ExpensesPage';
import FamilySetupPage from './pages/FamilySetupPage';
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
  }, []);

  const { user: authUser, logout, isAuthenticated } = useAuth0();
  useApiClient();
  const assistantConfig = useAssistantConfig(isAuthenticated);

  const user = authUser
    ? {
        name: authUser.name || authUser.email || 'Parent',
        avatarUrl: authUser.picture,
      }
    : undefined;

  const handleLogout = () => {
    clearIdleActivity();
    logout({ logoutParams: { returnTo: window.location.origin } });
  };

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
    onTimeout: handleLogout,
    enabled: isAuthenticated,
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
      label: 'Contacts',
      href: '/contacts',
      icon: <BookUser className="h-5 w-5" />,
      isActive: location.pathname === '/contacts',
      permission: 'CONTACTS_READ',
    },
    {
      label: 'Settings',
      href: '/settings',
      icon: <Settings className="h-5 w-5" />,
      isActive: location.pathname === '/settings',
    },
  ];

  return (
    <>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/auth/callback" element={<AuthCallback />} />
        <Route path="/invitations/accept" element={<AcceptInvitePage />} />
        <Route
          path="/*"
          element={
            <ProtectedRoute>
              <OnboardingGuard>
                <ShellWithBadges
                  navigationItems={navigationItems}
                  user={user}
                  onNavigate={handleNavigate}
                  onLogout={handleLogout}
                  showIdleCountdown={showIdleCountdown}
                  idleCountdownSeconds={remainingSeconds}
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
                      path="/contacts"
                      element={<RequirePermission permission="CONTACTS_READ"><ContactsPage /></RequirePermission>}
                    />
                    <Route path="/settings" element={<SettingsPage />} />
                    <Route
                      path="/onboarding"
                      element={
                        <RequirePermission permission="ONBOARDING" allowWithoutFamily>
                          <OnboardingPage />
                        </RequirePermission>
                      }
                    />
                    <Route
                      path="/family-setup"
                      element={<RequirePermission permission="CHILDREN_EDIT"><FamilySetupPage /></RequirePermission>}
                    />
                  </Routes>
                </ShellWithBadges>
              </OnboardingGuard>
            </ProtectedRoute>
          }
        />
      </Routes>

      {isAuthenticated && (
        <>
          <UpdateNotification />
          <OfflineIndicator />
          <InstallPrompt />
          <IdleTimeoutWarning
            isOpen={showWarning}
            remainingSeconds={remainingSeconds}
            onStayLoggedIn={resetTimer}
            onLogout={handleLogout}
          />
        </>
      )}
    </>
  );
};

export default App;
