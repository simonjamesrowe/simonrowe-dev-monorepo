import type { Parent, ParentRole } from '../../lib/api/client';

interface ParentsCardProps {
  parents: Parent[];
  /** The signed-in parent; only a primary parent may change somebody else's role. */
  currentParentId?: string;
  onAssignRole?: (parentId: string, role: ParentRole) => void;
}

const initials = (name: string) =>
  name
    .split(' ')
    .map((part) => part[0])
    .join('')
    .toUpperCase()
    .slice(0, 2);

/** The family's parents and their roles. Each family has exactly one primary parent. */
export function ParentsCard({ parents, currentParentId, onAssignRole }: ParentsCardProps) {
  // The API lets only a primary parent change someone else's role; offering it to anyone else
  // used to fail silently with a 403.
  const canAssignRoles = parents.find((p) => p.id === currentParentId)?.role === 'primary';

  return (
    <section className="cp-settings__card" aria-labelledby="parents-title">
      <header className="cp-settings__card-head">
        <div>
          <h3 id="parents-title" className="cp-settings__card-title">
            Parents
          </h3>
          <p className="cp-settings__card-sub">Each family has one primary parent.</p>
        </div>
      </header>
      {parents.length === 0 ? (
        <p className="cp-settings__muted cp-settings__pad">No parents assigned yet.</p>
      ) : (
        <ul className="cp-settings__rows">
          {parents.map((parent) => {
            const primary = parent.role === 'primary';
            const you = parent.id === currentParentId;
            return (
              <li key={parent.id} className="cp-settings__row">
                <span className="cp-settings__avatar" aria-hidden="true">
                  {initials(parent.fullName)}
                </span>
                <div className="cp-settings__who">
                  <p className="cp-settings__name">
                    {parent.fullName}
                    {you && <span className="cp-settings__chip cp-settings__chip--grey">You</span>}
                  </p>
                  {parent.email && <p className="cp-settings__meta">{parent.email}</p>}
                </div>
                <span className={`cp-settings__chip ${primary ? 'cp-settings__chip--teal' : 'cp-settings__chip--violet'}`}>
                  {primary ? 'Primary' : 'Co-parent'}
                </span>
                {canAssignRoles && !you && onAssignRole && (
                  <button
                    type="button"
                    className="cp-button cp-button--secondary cp-button--sm"
                    aria-label={primary ? `Make ${parent.fullName} a co-parent` : `Make ${parent.fullName} a primary parent`}
                    onClick={() => onAssignRole(parent.id, primary ? 'co-parent' : 'primary')}
                  >
                    {primary ? 'Make co-parent' : 'Make primary'}
                  </button>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
