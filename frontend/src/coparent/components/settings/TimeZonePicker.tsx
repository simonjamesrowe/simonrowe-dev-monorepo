import { ChevronDown, Search } from 'lucide-react';
import { useMemo, useState } from 'react';

import { allTimeZones, describeZone, searchTimeZones, zoneCity, zoneId, zoneOffset } from './timeZones';

/** More than this and the list asks for a longer search instead of rendering hundreds of rows. */
const MAX_SHOWN = 40;

interface TimeZonePickerProps {
  id: string;
  value: string;
  onChange: (zone: string) => void;
  describedBy?: string;
}

/**
 * A searchable time zone list: an ARIA 1.2 combobox, so typing "new y" offers New York and the
 * arrow keys and Enter choose. Nothing is chosen until an option is picked, so leaving the field
 * mid-search keeps the zone that was there.
 */
export function TimeZonePicker({ id, value, onChange, describedBy }: TimeZonePickerProps) {
  const zones = useMemo(() => allTimeZones(), []);
  // null while the list is closed; the field then shows the chosen zone rather than a search.
  const [query, setQuery] = useState<string | null>(null);
  const [active, setActive] = useState(0);
  const open = query !== null;
  const matches = useMemo(() => (query === null ? [] : searchTimeZones(zones, query)), [zones, query]);
  const shown = matches.slice(0, MAX_SHOWN);
  const listId = `${id}-options`;
  const optionId = (index: number) => `${id}-option-${index}`;

  const openList = () => {
    if (!open) {
      setQuery('');
      setActive(0);
    }
  };
  const close = () => setQuery(null);
  const choose = (zone: string) => {
    onChange(zone);
    close();
  };

  const onKeyDown = (event: React.KeyboardEvent<HTMLInputElement>) => {
    switch (event.key) {
      case 'ArrowDown':
        event.preventDefault();
        if (!open) openList();
        else setActive((index) => Math.min(index + 1, shown.length - 1));
        break;
      case 'ArrowUp':
        event.preventDefault();
        setActive((index) => Math.max(index - 1, 0));
        break;
      case 'Enter':
        if (open && shown[active]) {
          event.preventDefault();
          choose(shown[active]);
        }
        break;
      case 'Escape':
        if (open) {
          // Closing the list must not also cancel the form the picker sits in.
          event.preventDefault();
          event.stopPropagation();
          close();
        }
        break;
      default:
        break;
    }
  };

  return (
    <div className="cp-zone">
      <div className={`cp-zone__field${open ? ' is-open' : ''}`}>
        <Search size={16} aria-hidden="true" className="cp-zone__icon" />
        <input
          id={id}
          type="text"
          role="combobox"
          autoComplete="off"
          spellCheck={false}
          aria-autocomplete="list"
          aria-expanded={open}
          aria-controls={listId}
          aria-activedescendant={open && shown[active] ? optionId(active) : undefined}
          aria-describedby={describedBy}
          placeholder="Search for a city"
          value={open ? query : describeZone(value)}
          onClick={openList}
          onChange={(event) => {
            setQuery(event.target.value);
            setActive(0);
          }}
          onKeyDown={onKeyDown}
          onBlur={close}
        />
        <ChevronDown size={16} aria-hidden="true" className="cp-zone__icon" />
      </div>
      {open && (
        <ul id={listId} role="listbox" aria-label="Time zones" className="cp-zone__list">
          {shown.length === 0 ? (
            <li className="cp-zone__empty" role="presentation">
              No time zone matches “{query}”.
            </li>
          ) : (
            shown.map((zone, index) => (
              <li
                key={zone}
                id={optionId(index)}
                role="option"
                aria-selected={index === active}
                className={`cp-zone__option${index === active ? ' is-active' : ''}${zone === value ? ' is-current' : ''}`}
                // mousedown, not click: a click lands after the field's blur has closed the list.
                onMouseDown={(event) => {
                  event.preventDefault();
                  choose(zone);
                }}
                onMouseEnter={() => setActive(index)}
              >
                <span className="cp-zone__city">{zoneCity(zone)}</span>
                <span className="cp-zone__detail">
                  {[zoneId(zone), zoneOffset(zone)].filter(Boolean).join(' · ')}
                </span>
              </li>
            ))
          )}
          {matches.length > MAX_SHOWN && (
            <li className="cp-zone__empty" role="presentation">
              {matches.length - MAX_SHOWN} more. Keep typing to narrow the list.
            </li>
          )}
        </ul>
      )}
    </div>
  );
}
