import { Check, Copy, Globe, Mail, Phone } from 'lucide-react';

import type { Contact } from '../../types/contacts';
import { ChildDots } from '../documents/ChildDot';
import { forText, formatInstant, type DocChild } from '../documents/documentText';

import { isEmail, mailtoHref, roleLine, safeWebsite, telHref } from './contactText';

/**
 * One contact in the address book. The name opens the drawer; the actions beside it call, email,
 * copy or open the website in one tap. The card is not itself a button, because buttons and links
 * cannot nest.
 */
export function ContactCard({
  contact,
  children,
  copiedKey,
  onCopy,
  onOpen,
}: {
  contact: Contact;
  children: DocChild[];
  copiedKey: string | null;
  onCopy: (key: string, text: string) => void;
  onOpen: () => void;
}) {
  const phone = contact.phones[0];
  const email = contact.emails.find((entry) => isEmail(entry.value));
  const website = safeWebsite(contact.website);
  const role = roleLine(contact);
  // A number is what a parent most often needs to paste somewhere; an address when there is none.
  const copyable = phone ? { what: 'number', text: phone.value } : email ? { what: 'email', text: email.value } : null;
  const copyKey = `card-${contact.id}`;
  const copied = copiedKey === copyKey;
  const nameId = `contact-card-${contact.id}`;

  return (
    <article className="contact-card" aria-labelledby={nameId}>
      <button type="button" className="contact-card__open" onClick={onOpen}>
        <span id={nameId} className="contact-card__name">{contact.name}</span>
        {role && <span className="contact-card__role">{role}</span>}
        <span className="contact-card__for">
          <ChildDots ids={contact.childIds} children={children} />
          {forText(contact.childIds, children)}
          {contact.archivedAt ? ` · Archived ${formatInstant(contact.archivedAt)}` : ''}
        </span>
      </button>
      {(phone || email || copyable || website) && (
        <div className="contact-card__actions">
          {phone && (
            <a className="contact-action" href={telHref(phone.value)} aria-label={`Call ${contact.name}`}>
              <Phone size={15} aria-hidden="true" /> Call
            </a>
          )}
          {email && (
            <a className="contact-action" href={mailtoHref(email.value)} aria-label={`Email ${contact.name}`}>
              <Mail size={15} aria-hidden="true" /> Email
            </a>
          )}
          {copyable && (
            <button
              type="button"
              className={`contact-action${copied ? ' is-copied' : ''}`}
              aria-label={copied ? 'Copied' : `Copy ${contact.name}'s ${copyable.what}`}
              onClick={() => onCopy(copyKey, copyable.text)}
            >
              {copied ? <Check size={15} aria-hidden="true" /> : <Copy size={15} aria-hidden="true" />}
              {copied ? 'Copied' : 'Copy'}
            </button>
          )}
          {website && (
            <a
              className="contact-action"
              href={website}
              target="_blank"
              rel="noopener noreferrer"
              aria-label={`Open ${contact.name}'s website`}
            >
              <Globe size={15} aria-hidden="true" /> Website
            </a>
          )}
        </div>
      )}
    </article>
  );
}
