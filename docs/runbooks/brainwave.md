# Not Learning is Concerning (`notlearningisconcerning.simonrowe.dev`)

**It was called Brainwave until 2026-12-30.** Only what people see changed: the name, the address,
and the link in the reminder email. The package, API paths, settings, database and volume are
still `brainwave`, because the children's progress is stored under it. The old address forwards here.

A learning game for children in Years 3 to 6 (spec `specs/060-brainwave/`). It has spelling, maths, grammar,
reading and, for Year 6, timed SATs practice.
It has a database of its own (`brainwave`) and a volume of its own (`brainwave-media`).

## Switching it on

It ships switched off: every route answers 503 until `BRAINWAVE_ENABLED=true` is in the Pi's
`.env`. In order:

1. **Auth0**, the **Coparent App**, Settings. It is CoParent's application because that is the only
   one that puts a verified email address in the token, and helpers are known by theirs:
   - Allowed Callback URLs: add `https://notlearningisconcerning.simonrowe.dev/grown-ups`
   - Allowed Logout URLs: add `https://notlearningisconcerning.simonrowe.dev`
   - Allowed Web Origins: add `https://notlearningisconcerning.simonrowe.dev`
2. **`.env`** on the Pi: `BRAINWAVE_ENABLED=true`, then
   `docker compose -f docker-compose.prod.yml up -d --no-deps backend`.
3. **nginx** loads a changed configuration when it starts, and every deploy restarts it. If the
   checkout was changed any other way: `docker compose -f docker-compose.prod.yml restart nginx`.
4. Open `https://notlearningisconcerning.simonrowe.dev/grown-ups`, sign in, add the children, and choose "Set up
   this laptop" on each laptop they use.

The address is probed by the watchdog (`scripts/monitor-prod.sh`), the GitHub heartbeat
(`scripts/prod-heartbeat.sh`) and the uptime panel (`dashboard.uptime.targets`). If it ever changes
again, change those three only once the new address is serving: until nginx knows the name, the
watchdog would restart the live site's frontend for it.

## Who can do what

| | Signs in with | Can reach |
| --- | --- | --- |
| The owner: whoever set the game up | Auth0, `DEV_PORTAL_ADMIN` the first time, then their Auth0 subject | `/api/brainwave/family/**` |
| A helper: another grown-up the owner added | The account they already have for CoParent, with a verified email address | The same, except what is marked `@OwnerOnly` |
| A laptop that is set up | A token kept in its local storage for a year | The children's nicknames, and choosing or checking their pictures. Nothing else |
| A child | A token for 12 hours, after three secret pictures. Gone when the tab closes | `/api/brainwave/play/**`, for that child only |

Only hashes of the tokens are stored. The child's id always comes from the token, never from the
request. Five wrong tries at the pictures pause that child's sign-in for five minutes. Removing a laptop
in Settings signs out any child on it.

**Helpers.** In Settings, **Other grown-ups**, the owner adds a name and the email address that person
uses for CoParent. The address box suggests everybody else who has joined their family there, and
choosing one fills in the name. There is nothing to accept: they can sign in from that moment, and an email tells
them what the game is, how to see progress and where the video is (`/guide`). A helper can't add or
remove a child, let in other grown-ups, change the reminder or download the data.

- `GrownUps` works out who somebody is on every request, so removing a helper takes effect at once.
  A laptop they set up stays set up: remove that too.
- **A new endpoint under `/family` is open to helpers unless it says `@OwnerOnly`.** `HelpersApiTest`
  calls every one as a helper and as a stranger, and holds the exact list of owner-only ones.
- "This account can't open this game" is nearly always the wrong one of somebody's accounts, or a
  password account whose address was never verified: Auth0 leaves the address out until it is.
- "The email wasn't sent" in Settings means just that. They are in anyway; press **Email again**.
- What a helper writes under **Help** is emailed to the owner and kept in Settings, **What they think**.

**Well done messages.** Any grown-up can send a child one from Progress. The child's page asks for them every
15 seconds, so it pops up within seconds if they are playing, and otherwise when they next sign in. During a
round it waits in the corner without a sound; during a timed paper it is held back. At most ten
can be waiting for one child.

## Progress in CoParent

In Settings, **Show progress in CoParent**, the owner says which of their CoParent children each child
is. Everyone who can see that child in CoParent, family viewers included, then gets:

- **Learning this week** on the dashboard, and a **Learning** page with what they know and find tricky.
- A button to send the child a well done. It is the same list of messages as the game's own.
- An email at six on Sunday evening, in weeks when somebody played. It is on until a person turns
  off **Email me every Sunday** on the Learning page, which changes it for them alone.

Only somebody who can also open the game (the owner or a helper) sees **Open the game**, and is asked
under **Needs you** to scan school words that nobody has added. That starts the day before they are due and
stops two days after.

- CoParent calls the game (`LearningReports`), never the other way round. The game asks only
  which children the owner is a parent of and who else is in that family, through `CoparentFamily`.
- Names shown in CoParent are CoParent's. Nothing sent there says more than the game's Progress page.
- The link is `coparentChildId` on the game's child, and a unique index keeps it to one child each
  (`V082`). Choosing **Not shown in CoParent** stops everything above at once.
- Emails need `COPARENT_EMAIL_ENABLED`. One that could not be sent is tried again each hour until nine.
  `learning_emails` holds who has had this week's, so a restart never sends it twice.

**Each child chooses their own pictures**, the first time they play on a set-up laptop, and taps them
twice so they know they can remember them. If they forget, open Settings, **Change** beside their
name, then **Let them choose new secret pictures**. It takes effect at once, and also ends a
five-minute wait on the laptop where they choose. Until they choose, whoever is on the laptop can
choose for them; the same button puts that right.

**The pictures are not a password.** They stop a brother or sister playing as someone else, on a
laptop a grown-up has already set up.

**To see what a child sees**, open Progress and choose "See what … sees". The game opens on a copy of the
whole family, with a yellow bar across the top. Each grown-up has a copy of their own. Play anything: nothing reaches the child or the league. **Finish** throws the copy away, and so does the clock after twelve hours. A
copy has no finishing time, so it works after the children's bedtime. `Trials` makes the copies, under a family id starting `try:`.

**No analytics, session replay or consent bar** run on this hostname, and Auth0 is only loaded by
the grown-ups' pages.

## How the words work

- `V076CreateBrainwave` loads the two National Curriculum lists (109 and 104 words) with sentences
  written for them.
- A round is filled in this order: this week's school words not yet right today, words missed or due
  a two-week check, the list for the child's years, extra words, then the ones seen longest ago. So
  there is always a round.
- **Extra words** are picked by code from a British dictionary by spelling pattern. The model
  (`BRAINWAVE_MODEL`) only writes a sentence and says whether the word suits a child. Code checks the
  sentence.
- `WordWorker` runs every 20 seconds, writing sentences, then recording. School words come first.
- **A photo of the spelling book is read twice, separately, and never stored.** A word both readings
  found, that at least one was sure of, and that is in the dictionary, goes straight to the child.
  A grown-up is asked only about the rest. If one reading fails, they are asked about every word.

### The voice

It is the site's Google voice. One recording holds the word, the sentence, then the word. "Just the
word" plays from where the last part starts, which `SpeechParts` finds from the silences. A comma splits
the sentence, so there may be more than three parts: what marks the last word is the pause before it. If
that can't be told, "Just the word" plays the whole recording. **Nobody has to listen to anything.** The
**Listen** page shows words a child said sounded wrong, which they are shown instead of hearing.

Its characters come out of the same 1,000,000 a month as the site's narration: 200,000 at most,
100,000 of them for extra words. When it runs out, or no key is set, a word with no recording is
shown, then covered as soon as typing starts.

| What you see | Why, and what to do |
| --- | --- |
| A word sounds wrong | **Listen**: change the sentence, which records it again, or "Show it, don't say it" |
| "The words are still being recorded" | Only a practice test needs recordings. Look for `WordWorker` in the backend log |
| No sentence for a school word | The model call failed. It is tried again; the word is still played |
| No weekly email | `BRAINWAVE_EMAIL_ENABLED`, and an address in Settings. Sent at 18:00 on the child's scan day |

## How the maths works

- **Every question is made by code**, in `com.simonrowe.brainwave.skills`: 29 skills for Years 3 and 4,
  33 for Years 5 and 6. No model is involved, so nothing is paid for and no answer is guessed.
  `SkillsTest` makes 1,500 of each and works every sum out a second way.
- A round is two questions on each of three skills: ones to go over, ones being learnt, then new ones.
  Those that need the notepad come last.
- **Got** is four of the last five right first go, over at least two days. **Shiny** is still right two
  weeks later. A skill never goes backwards.
- **The question is stored in the round as it was asked** (`maths_rounds`), so a deploy half way
  through a round changes nothing. The browser is not sent an answer until the question is over.
- A right amount in the wrong form, such as 2/4 when 1/2 was asked for, says so and costs no go.
- **To add a skill**, add it to `LowerMaths` or `UpperMaths`. **Never change or reuse a key**: a
  child's progress is stored under it.
- Fractions are written `{3/4}` in every text, and the browser stacks them. A written method is text,
  three characters to a square.

## How the grammar works

- It is played by the same rules as maths (`SkillGame`), with its own rounds, answers and progress.
- **Every question is written out** in `backend/src/main/resources/brainwave/grammar/`, because language cannot
  be made up by code as a sum can: 579 of them, on 22 skills for Years 3 and 4 and 24 for Years 5 and 6. The format is described
  on `GrammarBook`, which stops the app starting if a file breaks it.
- **When adding questions, look for a second answer that is just as right** and either reword the
  question or accept both. Marking is exact, so a fair answer that was not thought of is marked wrong. Two
  independent readings, neither shown the answers, found thirteen like that in the first set.
- Straight, curly, single and double speech marks all count.
- As in maths, **never change or reuse a skill's key** (`g3-verbs`).

## The films

Fifty-six, all under a minute: one for every grammar skill, and ten for the maths that is easier seen
than read. There is no video file. The picture is drawn in time with a recording, so it is sharp at any
size and the words are always on screen.

**When a child sees one:**

- **Before their first question ever on that skill.** `SkillGame.Question.fresh` is true until there is a
  `SkillProgress` for it. The round waits, and they can go straight to the question.
- **Whenever they press Explain this** beside a question. What they have typed is kept, and nothing is sent.
- Beside the skill on its subject's page, and at the end of a round where it went wrong.
- Never in a test or a timed paper.

A grown-up can watch any of them from the Curriculum page (`/grown-ups/films/<skill>`).

**What they are made from**, in `frontend/src/brainwave/films/`:

- Grammar is written out in `lessons-3-4.txt` and `lessons-5-6.txt`: what is said, what is on the board,
  which words light up and when, and the rule, the trick and the extra examples shown underneath. The
  format is described on `lessonText.ts`. `LessonBoard.tsx` draws it.
- Maths is `scripts.json` for the words and `FilmArt.tsx` for the drawing.
- After changing what is said, run `node frontend/src/brainwave/films/make-voices.mjs` with the Google
  voice key set. It records only the films whose words changed, and writes when each scene starts to
  `cues.json`. Google allows so many requests a minute, so it waits and tries again when told to.
- Changing only what is on the board needs no recording.
- The recordings ship with the app, so playing one spends none of the monthly characters.

**A new grammar skill needs a film**, and a film's sentences must not be ones the game asks about.
`films.test.tsx` reads the question files and fails on either.

## Tunes and stars

- `sounds.ts` makes the tunes in the browser. There are no sound files. A right answer is bells going up,
  starting a note higher with each question. A wrong one is low, round and quiet, on purpose: it must
  not sound like a buzzer. Asking to be shown is met with silence, and so is every answer in a test.
- A tune stops the moment a word is spoken (`stopSound` calls `hush`), so it never covers a spelling.
- The bell at the top of the page turns the tunes off on that laptop. It does not touch the spoken words.
- `Cheer.tsx` is the stars, and is still for someone whose laptop asks for less movement.

## SATs practice

Year 6 only: grammar and punctuation, reading, arithmetic, and maths reasoning, each as long as the real
paper or as a short go. The spelling paper is the practice test under Spelling.

- **Nothing in them comes from a real paper**, and each question is worth one mark, so a result is
  not a scaled score. The questions come from the same places as everyday practice.
- The time is kept by the server. Closing the laptop does not stop it, and what was typed is marked when time runs out.
- Each answer also counts as ordinary practice, so what went wrong comes round again.

## How the reading works

- **`StoryJudge` checks every story before a child sees it, so nobody has to approve them.** A model
  says whether it suits the age, and answers all twelve questions without being told the answers. Code
  marks it. A question it gets wrong twice is taken out, because a child could fairly get it wrong too.
  A story that is unsuitable, or has fewer than eight questions left, is left out, with the reason.
- `WordWorker` checks one story at a time, about three seconds each, so all forty are ready within
  half an hour of the deploy that adds them. One that fails five times stays "Being checked".
- **`/grown-ups/stories` is there to disagree with the check**: read any story, leave it out or put it
  in, or take out a question, as long as four are left. What a grown-up decides is never checked again.
- The game starts with forty stories, twenty for Years 3 and 4 and twenty for Years 5 and 6, in
  `backend/src/main/resources/brainwave/stories/`. `V078CreateBrainwaveReading` loads them, to be checked.
  They are fables, myths and folk tales told again, four Just So stories, two poems out of copyright,
  true facts, and new stories. The format is described on `StoryBook`.
- **Each child gets three new stories a week.** After that, old ones come round again: each has twelve
  questions and four are asked at a time, so a story lasts three readings. So reading never stops.
- **It writes new stories itself.** When a child has fewer than six unread, `StoryWriter` writes one for their
  years, at most three a day in all, and whoever has fewest left comes first. Code picks what it is about and drops
  any question that breaks the rules on `StoryBook`. Then it is checked like any other. About 2p each
  (`BRAINWAVE_STORY_MODEL`). They are marked "Written for this game".
- **"Prove it"** is answered by clicking a sentence in the story. For the other questions, a wrong
  first answer marks the paragraph to read again, and the sentences that show the answer turn green
  at the end.
- A story's questions all right first go, over any number of readings, turn its book shiny.
- **To add a story**, add a file. It is only loaded by a new Mongock change unit that calls
  `StoryBook.seed`, which skips the ones already there. **Never rename a file or reorder questions**: a
  child's answers are stored under the story's name and the question's number.

## The grown-ups' tools

- **Curriculum** shows every skill for each child: not met yet, being learnt, to go over, got, or shiny.
  "Set as next" puts one skill at the front of their next round. It clears itself once played.
- **Finishing time**, in Settings, stops the game each evening until 05:00. A round
  already started can be finished; nothing new can be begun.
- **Download**, on Progress, is a zip of everything held about a child: a spreadsheet of answers, and the
  raw records. It holds no pictures or sign-in tokens.

## The helpers' video

`frontend/public/videos/game-helpers.mp4`, on `/guide` and under Help, is made by
`docs/videos/game-helpers/render.mjs` from screenshots of an invented family. It also writes the
picture in the email and the captions, which are in the page rather than a file because our nginx would serve
a `.vtt` as the wrong type. If a page it shows changes, retake that screenshot and render it again.

## Points

Questions worked out in the notepad, and every question about a story, earn double. Finishing all of
a story's questions earns 10 more. The daily limit covers every subject together.

`points` is a ledger with one line for each thing that earned any, whose id is the answer that earned it, so sending an
answer twice pays once. Totals are always added up from it. 150 a day at most. Weeks start on
Monday in London.

## Backups

Everything except signed-in sessions is in the nightly backup, under `databases/brainwave/`, with
recordings under `brainwave-media/`. After a restore each laptop is set up again.

- A restore of an archive made before Brainwave existed leaves its data alone.
- **Removed children stay removed.** `removals` keeps their ids, and a restore of an older backup
  takes them out again. They remain inside existing archives for about a week.

## Locally

`http://notlearningisconcerning.localhost:5173`, with `BRAINWAVE_ENABLED=true`. Set
`BRAINWAVE_MONTHLY_VOICE_CHARACTERS` low first: a new database starts recording both lists, about
21,000 characters.
