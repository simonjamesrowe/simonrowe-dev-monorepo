import { ChevronLeft, ChevronRight, Home, LogOut, Smile, User, Users, type LucideIcon } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom';

import { LeaveFamily } from '../components/settings/LeaveFamily';
import { zoneCity } from '../components/settings/timeZones';
import { viewerAccessSummary } from '../components/settings/viewerAccess';
import { useChildren, useCurrentUser, useInvitations, useParents, useViewers } from '../hooks/api';
import { useActiveFamily } from '../hooks/useMembership';

import { ChildrenSettings } from './settings/ChildrenSettings';
import { FamilySettings } from './settings/FamilySettings';
import { PeopleSettings } from './settings/PeopleSettings';
import { ProfileSettings } from './settings/ProfileSettings';

/** The width at which the app shell shows its sidebar, and Settings its section list beside the pane. */
const WIDE = '(min-width: 1024px)';

function useWideScreen(): boolean {
  const supported = typeof window !== 'undefined' && typeof window.matchMedia === 'function';
  const [wide, setWide] = useState(() => supported && window.matchMedia(WIDE).matches);
  useEffect(() => {
    if (!supported) return undefined;
    const media = window.matchMedia(WIDE);
    const onChange = () => setWide(media.matches);
    media.addEventListener?.('change', onChange);
    return () => media.removeEventListener?.('change', onChange);
  }, [supported]);
  return wide;
}

interface Section {
  key: string;
  label: string;
  icon: LucideIcon;
  group: 'family' | 'you';
  summary: string;
  /** Something here is waiting on someone, such as a pending invitation. */
  attention?: boolean;
  danger?: boolean;
  element: React.ReactNode;
}

const plural = (count: number, one: string, many = `${one}s`) => `${count} ${count === 1 ? one : many}`;

/** "Mia", "Mia and Leo", "Mia, Leo and Sam" */
function namesList(names: string[]): string {
  if (names.length <= 1) return names[0] ?? 'None added yet';
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/**
 * Settings: everything about the family that is not day-to-day use, one sub-page per section
 * (`/settings/family`, `/children`, `/people`, `/profile`, `/leave`). A section appears only for
 * someone holding its permission. On a phone `/settings` is the list of sections, each opening
 * as its own page; on a wide screen the list sits beside whichever section is open.
 */
const SettingsPage = () => {
  const { family, isLoading, can } = useActiveFamily();
  const familyId = family?.id;
  const location = useLocation();
  const wide = useWideScreen();
  // Waited for, not just read: until it loads nobody appears to have a profile, and a link
  // straight to /settings/profile would be sent back to the list.
  const { data: currentUser, isLoading: userLoading } = useCurrentUser();
  const currentParentId = currentUser?.profiles.find((profile) => profile.familyId === familyId)?.id;

  const canFamily = can('FAMILY_EDIT');
  const canChildren = can('CHILDREN_EDIT');
  const canPeople = can('VIEWERS_MANAGE');
  // Only a parent has a profile in the family: a viewer's name lives on their viewer record, so
  // renaming "their profile" would change a record nobody sees.
  const hasProfile = Boolean(currentParentId);

  // Read for the one-line summaries on the section list; each section reads its own as well, and
  // the query cache shares them.
  const { data: children = [] } = useChildren(canChildren ? familyId : undefined);
  const { data: parents = [] } = useParents(canPeople || hasProfile ? familyId : undefined);
  const { data: viewers = [] } = useViewers(canPeople ? familyId : undefined);
  const { data: invitations = [] } = useInvitations(canPeople && can('INVITATIONS_READ') ? familyId : undefined);

  if (isLoading || userLoading) {
    return (
      <div className="cp-settings">
        <h1 className="cp-settings__heading">Settings</h1>
        <p className="cp-settings__muted">Loading…</p>
      </div>
    );
  }
  if (!family) {
    return (
      <div className="cp-settings">
        <h1 className="cp-settings__heading">Settings</h1>
        <p className="cp-settings__muted">Set up your family to see its settings.</p>
      </div>
    );
  }

  const waiting = invitations.filter((invitation) => invitation.status === 'pending').length;
  const me = parents.find((parent) => parent.id === currentParentId);
  const sections: Section[] = [];
  if (canFamily) {
    sections.push({
      key: 'family',
      label: 'Family',
      icon: Home,
      group: 'family',
      summary: `${family.name} · ${zoneCity(family.timeZone)}`,
      element: <FamilySettings />,
    });
  }
  if (canChildren) {
    sections.push({
      key: 'children',
      label: 'Children',
      icon: Smile,
      group: 'family',
      summary: namesList(children.map((child) => child.fullName.split(' ')[0])),
      element: <ChildrenSettings />,
    });
  }
  if (canPeople) {
    sections.push({
      key: 'people',
      label: 'People',
      icon: Users,
      group: 'family',
      summary: [
        plural(parents.length, 'parent'),
        plural(viewers.length, 'viewer'),
        waiting > 0 ? `${waiting} invited` : null,
      ]
        .filter(Boolean)
        .join(' · '),
      attention: waiting > 0,
      element: <PeopleSettings />,
    });
  }
  if (can('FAMILY_LEAVE')) {
    sections.push({
      key: 'leave',
      label: 'Leave this family',
      icon: LogOut,
      group: 'family',
      summary: 'Removes your access',
      danger: true,
      element: <LeaveFamily family={family} />,
    });
  }
  if (hasProfile) {
    sections.push({
      key: 'profile',
      label: 'Your profile',
      icon: User,
      group: 'you',
      summary: me?.fullName ?? 'Your name',
      element: <ProfileSettings />,
    });
  }

  const atIndex = location.pathname.replace(/\/+$/, '') === '/settings';
  const groups = [
    { key: 'family' as const, title: family.name },
    { key: 'you' as const, title: 'You' },
  ].filter((group) => sections.some((section) => section.group === group.key));

  return (
    <div className={`cp-settings${atIndex ? ' cp-settings--index' : ''}`}>
      <h1 className="cp-settings__heading">Settings</h1>
      <div className="cp-settings__body">
        <nav className="cp-settings__nav" aria-label="Settings sections">
          {can('FAMILY_LEAVE') && <p className="cp-settings__about">{viewerAccessSummary(family)}</p>}
          {groups.map((group) => (
            <div key={group.key} className="cp-settings__group">
              <p className="cp-settings__group-title">{group.title}</p>
              <ul className="cp-settings__links">
                {sections
                  .filter((section) => section.group === group.key)
                  .map(({ key, label, icon: Icon, summary, attention, danger }) => (
                    <li key={key}>
                      <NavLink
                        to={`/settings/${key}`}
                        className={({ isActive }) =>
                          `cp-settings__link${isActive ? ' is-active' : ''}${danger ? ' cp-settings__link--danger' : ''}`
                        }
                      >
                        <span className={`cp-settings__link-icon cp-settings__link-icon--${key}`}>
                          <Icon size={18} aria-hidden="true" />
                        </span>
                        <span className="cp-settings__link-text">
                          <span className="cp-settings__link-label">{label}</span>
                          <span className="cp-settings__link-summary">{summary}</span>
                        </span>
                        {attention && (
                          <span className="cp-settings__dot" role="img" aria-label="Something is waiting" />
                        )}
                        <ChevronRight size={16} aria-hidden="true" className="cp-settings__chevron" />
                      </NavLink>
                    </li>
                  ))}
              </ul>
            </div>
          ))}
        </nav>

        <div className="cp-settings__pane">
          <Link to="/settings" className="cp-settings__back">
            <ChevronLeft size={16} aria-hidden="true" />
            Settings
          </Link>
          <Routes>
            <Route
              index
              element={
                // A wide screen has room for a section beside the list, so it opens the first.
                wide && sections[0] ? <Navigate to={`/settings/${sections[0].key}`} replace /> : null
              }
            />
            {sections.map((section) => (
              <Route key={section.key} path={section.key} element={section.element} />
            ))}
            {/* A section this person may not open (an old link) or that does not exist. */}
            <Route path="*" element={<Navigate to="/settings" replace />} />
          </Routes>
        </div>
      </div>
    </div>
  );
};

export default SettingsPage;
