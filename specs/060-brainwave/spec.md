# 060: Not Learning is Concerning, a learning game for Year 3 and Year 6

(Called Brainwave until 2026-12-30, and still `brainwave` in the code.)

Status: **parts 1 to 3 (spelling, maths, reading) built, and live at `notlearningisconcerning.simonrowe.dev`.** How it runs: `docs/runbooks/brainwave.md`.
The name (Brainwave) and the Seaside colours were chosen by Simon on 2026-12-30. "Shiny" stays as the word
for a sticker that is still known two weeks later.

Pip (Year 3) and Ziggy (Year 6) are invented. The voice is the site's own Google voice,
`en-AU-Chirp3-HD-Achird`.

## 1. The idea

A sticker album that fills up because you learned something.

- Every spelling word is a numbered sticker: **Need**, then **Got** when it is spelt right, then
  **Shiny** when it is right again two weeks later.
- Nothing is random and nothing is lost. There are no packs, coins, purchases or broken streaks.
- Friends and siblings compete in a weekly league, each answering questions for their own year.

TT Rockstars already covers times tables, so Brainwave leaves them alone.

## 2. Where the words come from

The two statutory lists are loaded once: 109 words for Years 3 and 4, and 104 for Years 5 and 6. A
school's weekly words are usually only in the child's spelling book, so **they need a photo of it**.
`SchoolNoteTranscriber` (Term Time) already reads a photographed page without keeping it, and
marks what it cannot read as `[unclear]`. Brainwave reuses that approach and a grown-up confirms
the words before they reach a child.

## 3. Features

### Spelling
- Hear the word, a sentence, then the word again. This is needed for sound-alikes (weight, wait).
- Typed on the laptop's own keys: Enter checks, Space says the word again. It is not an ordinary text
  box, so the browser cannot underline or correct the spelling. Touch screens get our own letters.
- A wrong answer is compared letter by letter, then typed once more. It returns the next day.
- "Look, cover, write, check" for learning, with the tricky letters underlined.
- **School words first, then no limit** (Simon, 2026-12-30). Each round is filled in this order:
  1. This week's school words, from the scan.
  2. Words to go over again: missed recently, or due their two-week check.
  3. The school's statutory list for the child's year.
  4. Extra words, without end. They start with this week's pattern, then follow the National
     Curriculum patterns, and get harder as the child gets them right.
- **The weekly scan** takes a photo per child. If a week has not been scanned by the evening
  chosen for that child, the grown-up is emailed, and rounds carry on from step 2.
- **Where extra words come from:** code picks words that fit a pattern from a British dictionary,
  commonest first, leaving out any already held or on a blocked list. A model then writes a sentence for each,
  25 at a time, and says whether it suits a child. New batches are made before a child runs out.
- **Practice test:** 20 words for Years 5 and 6 (10 for Years 3 and 4), one go each, marked at the end,
  as in the SATs spelling paper.
- **Checking the voice:** nobody can listen to an unlimited list. A person listens to school words,
  and to any word flagged as having two pronunciations ("minute", "separate").
  Other words go live, with a "That sounded wrong" button that takes the word out until it is checked.
- Practice is unlimited. Points still stop at 150 a day.
- **One recording a word.** Each is the word, the sentence, then the word. "Just the word" is cut from
  its end, because the voice asked for a single word starts or stops too sharply (measured on real clips).
  Code finds the last word from the pause before it. No recording waits for a person.

### Reading
- Short stories of 150 to 400 words, with four to six questions each.
- Question types follow the curriculum: find it, word meaning, read between the lines, predict,
  sum up, author's choice. **Prove it** asks the child to choose the sentence with the evidence.
- No reading aloud (Simon, 2026-12-30): the children read it themselves.
- Sources: out-of-copyright stories (Aesop, Kipling's *Just So Stories*, Andrew Lang), and new
  ones drafted by a model. A check by a model, marked by code, decides which stories and
  questions a child sees (Simon, 2026-12-30). Nobody has to approve them.

### Maths
- Questions come from code, not a model, so the answer is always right and practice never runs out.
- The app recognises an unsimplified answer (2/12 for 1/6) and says so, rather than marking it wrong.
- Wrong answers get a hint and a second go, then the working, set out on squared paper.
- **Working is done in a real notepad beside the laptop** (Simon, 2026-12-30). The app says when to
  use it, and never asks for working on screen. Those questions earn double.
- A round is six questions, two each on three skills. A child can also choose one skill, or take the
  arithmetic test: one go each, marked at the end.
- Built 2026-12-30: 29 skills for Year 3 and 33 for Year 6.

### Grammar and punctuation
- Played by the same rules as maths: 22 skills for Years 3 and 4, 24 for Years 5 and 6.
- Questions are written out, not made by code or a model: click on the word, type the word that fits,
  put in the missing punctuation, choose the right sentence, sort into kinds.
- Marking is exact, so every question has been checked for a second answer that is just as right.

### SATs practice
- Year 6 only. Four papers at the real pace: grammar and punctuation (50 questions, 45 minutes),
  reading (36, 60), arithmetic (36, 30), maths reasoning (35, 40), and a shorter go at each.
- A child can go back and change an answer. Nothing is marked until the end, and there is no scaled score.

### Films
- 20 to 60 seconds, one idea each, always followed by "Now you try".
- Drawn by the page in time with a recording, not a video file, with the words always on screen. Same
  voice as everything else, below.
- Made only where seeing it helps. The first ten (2026-12-30) are what a fraction says, equal
  fractions, telling the time, perimeter and swapping a ten; then area of a triangle, missing angles,
  adding fractions, percentages and ratio. More can follow what the children get wrong.

### Never running out
Asked for by Simon on 2026-12-30: there is always something to do, reusing material where needed.

| | New each week | Gone over again | When that is finished |
| --- | --- | --- | --- |
| Spelling | School words, then extra words | Missed words, and two-week checks | More extra words. No limit |
| Maths | Two topics | Topics not yet secure, then secure ones | The same topics with new numbers. No limit |
| Reading | Three stories a child | Stories from three or more weeks ago | Older stories with different questions |
| Mixed bag | | Six quick questions from anything already met | Put together fresh each time |

- **Every finish screen offers the next thing**, chosen by the app: words still needed first, then
  whichever subject has been played least that day.
- **What comes back first:** what was wrong, then what was seen longest ago. A question answered
  correctly is not repeated for two weeks unless nothing else is left.
- **Reading is the only subject that can run short of new material.** Each story is written with twelve questions, used four at a time, so it lasts three readings.
- **New stories are written as a child runs low** (Simon, 2026-12-30), and join only if they pass the check.
- Start with 20 stories a year group: about six weeks of new ones at three a week. After that, old
  ones come round with different questions.
- Reused questions earn the same points. The 150 a day stops anyone farming them, and the grown-up's
  finishing time still ends the evening.

### Points and leagues
| | Points |
| --- | --- |
| Right first go | 10 |
| Right on a second look | 5 |
| A sticker turns shiny | 20 |
| Maths worked out in the notepad | double |
| Being fast | 0 |
| Daily maximum | 150 |

- A league is one group of children. It restarts every Monday, and past winners stay on a shelf.
- Harder years earn no more, so an 8-year-old can beat a 10-year-old.
- "My best" compares a child with their own past weeks.
- Challenges: five questions each at their own level, played whenever suits.
- Friends can send a high five. There is no chat.

### Grown-ups
- What each child gets wrong, including the actual misspellings.
- The curriculum map (section 4), and setting a topic for the next session.
- **See what a child sees** (Simon, 2026-12-30): play a copy of the child's game, thrown away afterwards.
- A weekly note to copy for the tutor.
- League visibility, daily limit, finishing time, download and delete.

### Admin (Simon)
- Invite a family by email, resend, cancel, remove, and choose their league.
- Read any story, and leave out one that the check let in. Approve films before children see them.
- See what is live for each year, and what the voice and models cost.

## 4. Curriculum

From the [maths](https://www.gov.uk/government/publications/national-curriculum-in-england-mathematics-programmes-of-study/national-curriculum-in-england-mathematics-programmes-of-study)
and [English](https://www.gov.uk/government/publications/national-curriculum-in-england-english-programmes-of-study/national-curriculum-in-england-english-programmes-of-study)
programmes of study. Every question carries the objective it tests.

| Maths, Year 3 (33 objectives) | | Maths, Year 6 (49 objectives) | |
| --- | --- | --- | --- |
| Place value to 1,000 | 6 | Place value to 10,000,000 | 4 |
| Adding and subtracting | 4 | Four operations, long division | 9 |
| Multiplying and dividing (3, 4, 8) | 3 | Fractions, decimals, percentages | 11 |
| Fractions | 7 | Ratio and proportion | 4 |
| Measuring, money, time | 7 | Algebra | 5 |
| Shape | 4 | Measuring, area, volume | 7 |
| Charts | 2 | Shape | 5 |
| | | Position | 2 |
| | | Pie charts, line graphs, mean | 2 |

**Spelling patterns**
- Years 3 and 4: prefixes (un-, dis-, mis-, in-, re-, sub-, inter-, super-, anti-, auto-); endings
  -ation, -ly, -sure, -ture, -sion, -ous, -tion, -cian; y as in myth, ou as in young, ch as in
  echo and chef, -gue, -que, sc, ei; plural apostrophes; sound-alikes.
- Years 5 and 6: -cious, -tious, -cial, -tial, -ant, -ent, -able, -ible, -fer; hyphens; ei after c;
  ough; silent letters; sound-alikes.

**Secure** means four of the last five right first go, over at least two days, then checked again
two weeks later. (This said 8 of 10. With two questions a skill in a round, that took weeks.) Objectives an
app cannot check (drawing with a protractor, reading aloud) are shown as "do together".

Three dates matter:
- **10 to 13 May 2027**: Year 6 SATs. Grammar, punctuation and spelling on Monday, reading on
  Tuesday, maths on Wednesday and Thursday
  ([gov.uk](https://www.gov.uk/guidance/key-stage-1-and-key-stage-2-test-dates)).
- **From 5 June 2028**: the Year 4 multiplication tables check.
- A revised curriculum is due for first teaching in September 2028, so objectives are data, not code.

**Gap:** writing is not covered at all.

## 5. What it cannot do

It cannot watch a child work, mark writing, or notice why they are stuck or fed up. Writing still
needs a person. It suits practice that repeats: spelling and fluency. Grown-ups can copy a short
note of what a child gets wrong, to hand to a teacher or tutor.

## 6. Children's accounts and safety

- **Only adults are invited.** A parent accepts by email, agrees to the terms, then adds children.
- A child is a nickname, a mascot and a year group. No email, surname, birthday or photo.
- Children play on laptops or desktops. A parent signs in once on each; children then pick their mascot and three secret pictures.
  The device gets a child-only session that can play, but cannot see settings or other families.
- Friends see nickname, mascot, year, days played and points. Never wrong answers.
- Removing a family deletes its children, answers and league rows (backups: section 8).
- In the UK a child under 13 needs a parent's consent where consent is the legal basis, and the
  ICO's [Children's Code](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/childrens-information/childrens-code-guidance-and-resources/age-appropriate-design-a-code-of-practice-for-online-services/13-nudge-techniques/)
  covers design that pushes children to keep going. Hence no streaks, a daily limit and private
  defaults. **Get this checked before the first friend joins.**
- No analytics or session replay on child screens.

## 7. How it fits the monorepo

| Piece | Approach |
| --- | --- |
| Address | `notlearningisconcerning.simonrowe.dev`. The wildcard DNS already works; a separate domain can point at it later |
| Frontend | A new Vite entry, `frontend/brainwave/` and `src/brainwave/`, as Meals and CoParent are |
| Backend | `com.simonrowe.brainwave`, under `/api/brainwave/**`, with its own Mongo database, as CoParent has |
| Admin | A Brainwave section in the existing `/admin`, behind the same admin role |
| Sign-in | Auth0 for adults. The child session is new and needs a constitution amendment (Auth0 is the sole provider) |
| Invitations | CoParent's pattern: token, expiry, resend, history |
| Voice | The site's own Google voice, `en-AU-Chirp3-HD-Achird`, for words, stories and films. The existing integration, cached by content. About 100 characters a word: 21,000 for the 213 statutory words, and 100,000 for every 1,000 extra words, or 10% of the shared 1,000,000 a month. Extra words get their own monthly cap so they cannot starve the site's narration |
| Points | An append-only ledger written by the server. The browser never sends a score |
| Data | Mongock change units for indexes and lists. Backup and restore ship with part 1 (section 8) |

Collections in part 1: `families`, `children`, `words`, `word_sets`, `rounds`, `attempts`, `stickers`,
`points`, `sessions`, `voice_usage`, `removals`. The other parts add theirs.

## 8. Backups

A child's sticker album is weeks of work and exists nowhere else, so nothing goes live until a
restore has been tried. Brainwave joins the existing nightly backup to Google Drive (full, last 7 kept).

| Data | Backed up | Why |
| --- | --- | --- |
| Families, children, leagues, invitations | Yes | Cannot be recreated |
| Answers, stickers, points, challenges, league results | Yes | Cannot be recreated. This is the album, the league and the curriculum map |
| Scanned word lists, extra words, sentences | Yes | Holds your corrections |
| Stories, questions, objectives, limits and settings | Yes | Edited in the admin after they are first loaded |
| Voice clips and films | Yes, the files too | Could be made again, but that costs voice allowance |
| Photos of word lists | Never stored | Read once, then dropped |
| Children's signed-in devices | No | A parent signs in again after a restore |
| Secret pictures, invitation links | Yes, scrambled (hashed) | A backup must not let anyone sign in or join |

**How**
- Collections: the `brainwave` database is added to `BackupService` and `RestoreService`, under
  `databases/brainwave/`, as CoParent is under `databases/coparent/`.
- Files: clips and films live on their own `brainwave-media` volume and in the archive as
  `brainwave-media/`. Children's data is never put in `uploads/`, which anyone can read.
- Indexes: a restore drops them and Mongock does not run again, so restore re-creates them. Without
  the unique ones, a repeated answer could be paid points twice.
- Older backups, made before Brainwave existed, must leave its data alone rather than empty it.
- Points totals are recalculated from the ledger after a restore, never trusted from a stored total.

**Tests that must pass before part 1 ships**
- A test finds every Brainwave collection by itself and fails if one is not backed up, as
  `MealsBackupCoverageTest` does. Collections left out on purpose are named in it, with the reason.
- A round trip: back up a family, wipe it, restore it, and get the same album, points and clips.
- Once by hand: restore a real backup into a local copy.

**Deleted children**
- A removed family stays in the nightly backups until they age out, about a week. The parent is told.
- Restoring an older backup would bring them back. So removal also records the family's id, with no
  names, and a restore keeps that list and removes those families again.

**Limits**
- The backup runs at 22:00, so a restore can lose up to a day of play.
- Seven nights are kept. A fault nobody notices for longer than that cannot be undone, which is
  another reason for the grown-up "download" button.
- Clips make every backup bigger: about 16 MB for each 1,000 words (14 real clips averaged 16 KB).

**Fixed in existing code first (2026-12-30):** the safety copy made before a restore was deleted even
when the restore failed, had no manifest so could not have been restored, and left out every private
file. It now holds what the nightly backup does (except search embeddings, which can be made again) and is
kept if a restore stops part way. Brainwave's files are added in one place,
`BackupService.exportStoredFiles`, which both use.

## 9. Build order

Each part is usable on its own. Spelling is first because it is needed weekly.

1. **Spelling at home.** Family, two children, picture sign-in, statutory lists, the weekly scan, voice,
   school-first rounds, extra words, album, points, the two-child league, the "what's next" choice, and backup and restore.
2. **Maths.** Question generators for both years, done with a notepad.
3. **Reading.** Twenty stories per year with twelve questions each, prove-it questions.
4. **Grammar, films, SATs practice, new stories and grown-up tools**, in one part. Ahead of friends
   because the SATs have a date, 10 May 2027.
5. **Friends.** Invitations, consent, leagues, challenges, admin. Not started.

Attempts are tagged with objectives from part 1, so the map has history when it arrives.
