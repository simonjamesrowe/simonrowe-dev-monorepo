# Not Learning is Concerning (`notlearningisconcerning.simonrowe.dev`)

**It was called Brainwave until 2026-12-30.** Only what people see changed: the name, the address,
and the link in the reminder email. The package, API paths, settings, database and volume are
still `brainwave`, because the children's progress is stored under it. The old address forwards here.

A learning game for children in Years 3 to 6 (spec `specs/060-brainwave/`). Parts 1 to 3 are
spelling, maths and reading.
It has a database of its own (`brainwave`) and a volume of its own (`brainwave-media`).

## Switching it on

It ships switched off: every route answers 503 until `BRAINWAVE_ENABLED=true` is in the Pi's
`.env`. In order:

1. **Auth0**, the main site's application (the one Meals uses), Settings:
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
| Grown-up | Auth0, `DEV_PORTAL_ADMIN` | `/api/brainwave/family/**` |
| A laptop that is set up | A token kept in its local storage for a year | The children's nicknames, and choosing or checking their pictures. Nothing else |
| A child | A token for 12 hours, after three secret pictures. Gone when the tab closes | `/api/brainwave/play/**`, for that child only |

Only hashes of the tokens are stored. The child's id always comes from the token, never from the
request. Five wrong tries at the pictures pause that child's sign-in for five minutes. Removing a laptop
in Settings signs out any child on it.

**Each child chooses their own pictures**, the first time they play on a set-up laptop, and taps them
twice so they know they can remember them. If they forget, open Settings, **Change** beside their
name, then **Let them choose new secret pictures**. It takes effect at once, and also ends a
five-minute wait on the laptop where they choose. Until they choose, whoever is on the laptop can
choose for them; the same button puts that right.

**The pictures are not a password.** They stop a brother or sister playing as someone else, on a
laptop a grown-up has already set up.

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

- **Every question is made by code**, in `com.simonrowe.brainwave.maths`: 29 skills for Years 3 and 4,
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

## How the reading works

- **`StoryJudge` checks every story before a child sees it, so nobody has to approve them.** A model
  says whether it suits the age, and answers all twelve questions without being told the answers. Code
  marks it. A question it gets wrong twice is taken out, because a child could fairly get it wrong too.
  A story that is unsuitable, or has fewer than eight questions left, is left out, with the reason.
- `WordWorker` checks one story at a time, about three seconds each, so all forty are ready within
  half an hour of the deploy that adds them. One that fails five times stays "Being checked".
- **`/grown-ups/stories` is there to disagree with the check**: read any story, leave it out or put it
  in, or take out a question, as long as four are left. What a grown-up decides is never checked again.
- There are forty stories, twenty for Years 3 and 4 and twenty for Years 5 and 6, in
  `backend/src/main/resources/brainwave/stories/`. `V078CreateBrainwaveReading` loads them, to be checked.
  They are fables, myths and folk tales told again, four Just So stories, two poems out of copyright,
  true facts, and new stories. The format is described on `StoryBook`.
- **Each child gets three new stories a week.** After that, old ones come round again: each has twelve
  questions and four are asked at a time, so a story lasts three readings. So reading never stops.
- **"Prove it"** is answered by clicking a sentence in the story. For the other questions, a wrong
  first answer marks the paragraph to read again, and the sentences that show the answer turn green
  at the end.
- A story's questions all right first go, over any number of readings, turn its book shiny.
- **To add a story**, add a file. It is only loaded by a new Mongock change unit that calls
  `StoryBook.seed`, which skips the ones already there. **Never rename a file or reorder questions**: a
  child's answers are stored under the story's name and the question's number.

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
