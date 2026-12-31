import { useId, useState } from 'react';

import { usePraise, useSendPraise } from '../../hooks/api';
import { apiErrorMessage } from '../../lib/api/errorMessage';
import { formatDay } from '../calendar/eventSummary';

const SIGNED = 'coparent.learning.signed';

interface WellDoneProps {
  familyId: string;
  childId: string;
  name: string;
}

/** The button that opens the form. The form, and what has been sent, are fetched only then. */
export function WellDone(props: WellDoneProps) {
  const [open, setOpen] = useState(false);
  return open ? (
    <WellDoneForm {...props} onClose={() => setOpen(false)} />
  ) : (
    <button
      type="button"
      className="cp-button cp-button--secondary cp-button--sm learning-send"
      onClick={() => setOpen(true)}
    >
      Send {props.name} a well done
    </button>
  );
}

/** Pops up on the child's screen, straight away if they are playing. */
function WellDoneForm({ familyId, childId, name, onClose }: WellDoneProps & { onClose: () => void }) {
  const id = useId();
  const [text, setText] = useState('');
  // Children know people as Grandma or Dad, so the name is theirs to type, and is remembered.
  const [signed, setSigned] = useState(() => localStorage.getItem(SIGNED) ?? '');
  const sent = usePraise(familyId, childId);
  const send = useSendPraise(familyId, childId);
  const picks = [`Well done, ${name}!`, "I'm so proud of you!", 'Brilliant work this week!', 'Keep going!'];

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    send.mutate(
      { text, signed },
      {
        onSuccess: () => {
          localStorage.setItem(SIGNED, signed);
          setText('');
        },
      },
    );
  };

  return (
    <form className="learning-form" aria-label={`Send ${name} a well done`} onSubmit={submit}>
      <div className="learning-form__picks" role="group" aria-label="Ready-made messages">
        {picks.map((pick) => (
          <button
            key={pick}
            type="button"
            className={`document-chip${text === pick ? ' is-on' : ''}`}
            aria-pressed={text === pick}
            onClick={() => setText(pick)}
          >
            {pick}
          </button>
        ))}
      </div>
      <div className="expense-field">
        <label className="expense-field__label" htmlFor={`${id}-text`}>
          Your message
        </label>
        <textarea
          id={`${id}-text`}
          className="expense-input expense-textarea"
          rows={2}
          maxLength={140}
          value={text}
          onChange={(event) => setText(event.target.value)}
        />
      </div>
      <div className="expense-field">
        <label className="expense-field__label" htmlFor={`${id}-signed`}>
          From, as {name} knows you
        </label>
        <input
          id={`${id}-signed`}
          className="expense-input"
          maxLength={40}
          placeholder="Grandma"
          value={signed}
          onChange={(event) => setSigned(event.target.value)}
        />
      </div>
      <div className="learning-form__actions">
        <button
          type="submit"
          className="cp-button cp-button--primary cp-button--sm"
          disabled={!text.trim() || !signed.trim() || send.isPending}
        >
          Send
        </button>
        <button type="button" className="cp-button cp-button--secondary cp-button--sm" onClick={onClose}>
          Close
        </button>
        <span role="status">
          {send.isSuccess && !text && `Sent. ${name} will see it as soon as they're playing.`}
        </span>
      </div>
      {send.isError && (
        <p className="expense-field__error" role="alert">
          {apiErrorMessage(send.error, "That wasn't sent. Try again.")}
        </p>
      )}
      {sent.data && sent.data.length > 0 && (
        <ul className="learning-form__sent" aria-label={`Sent to ${name}`}>
          {sent.data.map((each, index) => (
            <li key={index}>
              <strong>“{each.text}”</strong> from {each.signed}.{' '}
              {each.seenOn ? `Seen ${formatDay(each.seenOn)}` : 'Not seen yet'}
            </li>
          ))}
        </ul>
      )}
    </form>
  );
}
