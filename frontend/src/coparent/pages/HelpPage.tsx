import { Mail } from 'lucide-react';
import { useEffect, useRef, type ReactNode } from 'react';
import { Link } from 'react-router-dom';

import { pendingInviteToken } from '../lib/invitations/pendingInvite';

interface Question {
  question: string;
  answer: ReactNode;
}

/**
 * The questions people being invited really get stuck on. "Welcome" and "dev-igsu3mpz" are what
 * Auth0's own sign-up page says: if that page is ever branded, change them here, in
 * InvitationMailer and in the video (docs/videos/coparent-join).
 */
const SIGNING_UP: Question[] = [
  {
    question: 'Do I really need an account?',
    answer: (
      <p>
        Yes. CoParent holds a family&apos;s private details, so everyone has their own account,
        even someone who is only looking. The invitation on its own doesn&apos;t make one for you.
      </p>
    ),
  },
  {
    question: 'Which email address do I use?',
    answer: (
      <p>
        The one your invitation was sent to. The invitation only works for that address. If you
        would rather use another one, ask the person who invited you to change it: they can do that
        in Settings, under People.
      </p>
    ),
  },
  {
    question: 'Do I need Gmail or a Google account?',
    answer: (
      <p>
        No. Any email address works: choose a password instead of pressing Continue with Google.
        Google is only quicker if your invitation went to an address you already use with Google.
      </p>
    ),
  },
  {
    question: 'The page says “Welcome” and “dev-igsu3mpz”. Is it safe?',
    answer: (
      <p>
        Yes, that is the right page. A company called Auth0 looks after signing in for CoParent,
        and &ldquo;dev-igsu3mpz&rdquo; is just its name for us. Its address ends in{' '}
        <strong>auth0.com</strong>. CoParent never sees your password.
      </p>
    ),
  },
  {
    question: 'I made a password, and now it wants me to verify my email',
    answer: (
      <p>
        Look for an email asking you to verify your address, and check your junk folder too. Press
        the link in it. Then go back to your invitation email, press Join again, press &ldquo;I
        already have a CoParent account&rdquo; and sign in.
      </p>
    ),
  },
  {
    question: 'I used Google once and a password another time',
    answer: (
      <p>
        Those count as two separate accounts, even with the same address. Always sign in the way
        you did when you joined the family.
      </p>
    ),
  },
  {
    question: 'I’ve forgotten my password',
    answer: (
      <p>
        On the &ldquo;Welcome&rdquo; page press <strong>Log in</strong>, then{' '}
        <strong>Reset password</strong>. If you joined with Google you have no CoParent password:
        press Continue with Google.
      </p>
    ),
  },
];

const THE_INVITATION: Question[] = [
  {
    question: 'I can’t find the invitation email',
    answer: (
      <p>
        Search your email for &ldquo;CoParent&rdquo; and look in junk. If it isn&apos;t there, ask
        the person who invited you to send it again.
      </p>
    ),
  },
  {
    question: 'It says the link has expired, or no longer works',
    answer: (
      <p>
        An invitation lasts seven days, and sending a new one switches off the old one. Use the
        button in the newest email. If that one has expired, ask for another.
      </p>
    ),
  },
  {
    question: 'It opened inside Gmail or another app',
    answer: (
      <p>
        Face ID can&apos;t be set up there. Use that app&apos;s menu to open the page in Safari or
        Chrome, or copy the link and paste it into Safari or Chrome yourself.
      </p>
    ),
  },
];

const USING_IT: Question[] = [
  {
    question: 'My phone doesn’t have Face ID',
    answer: <p>Use your fingerprint, or the PIN you unlock your phone with. They work the same way.</p>,
  },
  {
    question: 'I’ve got a new phone',
    answer: (
      <p>
        Open CoParent on it. If it doesn&apos;t recognise you, sign in the way you first did, and
        it will help you set up Face ID on the new phone.
      </p>
    ),
  },
  {
    question: 'What can a family viewer see?',
    answer: (
      <p>
        The family&apos;s calendar and whatever else the parents choose to share. A viewer
        can&apos;t change anything, so you can&apos;t break anything by looking around.
      </p>
    ),
  },
  {
    question: 'Is there an app to install?',
    answer: (
      <p>
        No, it is a website. To open it like an app on an iPhone, open CoParent in Safari, tap{' '}
        <strong>Share</strong>, then <strong>Add to Home Screen</strong>.
      </p>
    ),
  },
];

/**
 * How to join a family, for someone who has just been invited: the video, the two ways to make
 * an account, and the questions people get stuck on. Public and outside the passkey lock, because
 * the person who needs it has no account yet. The invitation email, the invitation page and the
 * sign-in page link here.
 *
 * The video is a static file rather than a media library asset: it shows this app's own screens,
 * so it ships and changes with them. Its source is docs/videos/coparent-join. It is narrated but
 * has no captions track: its own words are on the picture, and the steps below say the same.
 */
const HelpPage = () => {
  const hasInvitation = pendingInviteToken() !== null;
  const video = useRef<HTMLVideoElement>(null);

  useEffect(() => {
    const before = document.title;
    document.title = 'Help joining CoParent';
    return () => {
      document.title = before;
    };
  }, []);

  return (
    <main className="coparent-join coparent-help">
      <div className="coparent-help__column">
        <header>
          <p className="coparent-join__brand">CoParent</p>
          <h1 className="coparent-help__title">How to join your family</h1>
          <p className="coparent-help__lead">
            You&apos;ve been invited, and you need to create an account to get in. It takes about
            two minutes. Watch the video, or follow the steps under it.
          </p>
        </header>

        <figure className="coparent-help__film">
          <video
            ref={video}
            controls
            playsInline
            preload="none"
            poster="/videos/coparent-join-poster.jpg"
            width={864}
            height={1080}
            aria-label="How to join a family on CoParent"
            onEnded={() => {
              // Back to the title picture, rather than stopping on the last frame.
              video.current?.load();
            }}
          >
            <source src="/videos/coparent-join.mp4" type="video/mp4" />
          </video>
          <figcaption>About a minute, with sound. The steps below say the same.</figcaption>
        </figure>

        <section aria-labelledby="help-steps">
          <h2 id="help-steps" className="coparent-help__heading">
            Step by step
          </h2>
          <ol className="coparent-join__steps">
            <li>
              <strong>Open your invitation email on your phone and press Join.</strong> It should
              open in Safari or Chrome, not inside Gmail.
            </li>
            <li>
              <strong>Press &ldquo;Create my account&rdquo;,</strong> then choose one of these.
              <div className="coparent-help__options">
                <div className="coparent-help__option">
                  <h3>Continue with Google</h3>
                  <p>
                    Quickest, if your invitation came to a Gmail address or one you use with
                    Google. Press the Google button and pick that address. No new password.
                  </p>
                </div>
                <div className="coparent-help__option">
                  <h3>Email and password</h3>
                  <p>
                    Type the address your invitation came to, make up a password and press
                    Continue. Then press the link in the email that asks you to verify your
                    address, go back to your invitation, press Join again and sign in.
                  </p>
                </div>
              </div>
            </li>
            <li>
              <strong>Turn on Face ID,</strong> your fingerprint or your phone&apos;s PIN when
              asked. From then on, that is how you open CoParent.
            </li>
          </ol>
          {hasInvitation ? (
            <div className="coparent-join__actions">
              <Link to="/invitations/accept" className="coparent-join__button">
                <Mail aria-hidden="true" /> Open my invitation
              </Link>
            </div>
          ) : (
            <p className="coparent-join__tip">
              Ready? Go back to your invitation email and press the Join button.
            </p>
          )}
        </section>

        <Questions id="help-signing-up" title="Creating your account" items={SIGNING_UP} />
        <Questions id="help-invitation" title="Your invitation" items={THE_INVITATION} />
        <Questions id="help-using" title="Once you’re in" items={USING_IT} />

        <p className="coparent-help__end">
          Still stuck? Reply to your invitation email. It goes straight to the person who invited
          you.
        </p>
      </div>
    </main>
  );
};

function Questions({ id, title, items }: { id: string; title: string; items: Question[] }) {
  return (
    <section aria-labelledby={id}>
      <h2 id={id} className="coparent-help__heading">
        {title}
      </h2>
      {items.map(({ question, answer }) => (
        <details key={question} className="coparent-help__question">
          <summary>{question}</summary>
          <div className="coparent-help__answer">{answer}</div>
        </details>
      ))}
    </section>
  );
}

export default HelpPage;
