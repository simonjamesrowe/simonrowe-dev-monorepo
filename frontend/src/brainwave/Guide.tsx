import { Link } from 'react-router-dom'

import captions from './game-helpers.vtt?raw'
import { APP_NAME } from './name'

/** In the page rather than a file, because our nginx would not say a .vtt file is captions. */
const CAPTIONS = `data:text/vtt;charset=utf-8,${encodeURIComponent(captions)}`

const STEPS: [string, string][] = [
  ['Signing in', 'There’s nothing to accept. Press Sign in and use the same account as for CoParent: Continue with Google, or your email and password. Face ID doesn’t work here.'],
  ['See how they’re getting on', 'Progress is the first page. Choose a child at the top for their spelling, maths, grammar and reading, and what they got wrong.'],
  ['Tell them well done', 'On the same page, press Write a message. It pops up on their screen straight away if they’re playing, or when they next sign in.'],
  ['Play it yourself', 'Press “See what … sees”. It’s a copy, so nothing you do there counts. Press Finish at the top when you’re done.'],
  ['Add the week’s spellings', 'In Scan words, take a photo of the spelling book. The clear words go straight in, and you’re only asked about the doubtful ones.'],
  ['Choose what comes next', 'Curriculum shows everything for their years, with a short film for the grammar and some of the maths. Pick one thing for them to practise next.'],
  ['When they forget their pictures', 'In Settings, press Change beside their name, then “Let … choose new secret pictures”. You can change their year and finishing time there too.'],
  ['Set up a laptop', 'In Settings, on the laptop they’ll use, give it a name and press Set up this laptop. That signs you out, so they can’t open these pages.'],
]

/** The film and the steps, for the public page and for Help once signed in. */
export function Guide() {
  return (
    <>
      <video className="bw-guide__film" controls preload="metadata" playsInline poster="/videos/game-helpers.jpg" src="/videos/game-helpers.mp4">
        <track kind="captions" srcLang="en-GB" label="English" src={CAPTIONS} />
      </video>
      <dl className="bw-panel bw-guide__steps">
        {STEPS.map(([title, how]) => <div key={title}><dt>{title}</dt><dd>{how}</dd></div>)}
      </dl>
    </>
  )
}

/** Where the email points, so it opens without signing in. */
export function GuidePage() {
  return (
    <main className="bw-main bw-guide">
      <p className="bw-logo bw-logo--big">{APP_NAME}</p>
      <h1 className="bw-h1">How to help</h1>
      <p><Link className="bw-btn" to="/grown-ups">Open the grown-ups’ pages</Link></p>
      <Guide />
    </main>
  )
}
