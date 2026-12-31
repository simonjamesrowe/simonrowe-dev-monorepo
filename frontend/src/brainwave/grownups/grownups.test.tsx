import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import type { FamilyApi } from '../api'
import { filmOf } from '../films/films'
import type { Curriculum, Family, FamilyChild, FamilyWord, ListedStory, WholeStory } from '../types'
import { FamilyContext } from './family'
import { Gate, Pages } from './GrownUps'

vi.mock('../../pages/admin/schoolNoteImage', () => ({ prepareSchoolNoteImage: async () => new Blob(['small']) }))
const auth = vi.hoisted(() => ({ current: {} as Record<string, unknown> }))
vi.mock('@auth0/auth0-react', () => ({ useAuth0: () => auth.current, Auth0Provider: ({ children }: { children: React.ReactNode }) => children }))

const word = (over: Partial<FamilyWord> = {}): FamilyWord => ({
  id: 'minute', text: 'minute', source: 'SCHOOL', sentence: 'Wait a minute.', clip: 'm.mp3', problem: null, ...over,
})
const child = (over: Partial<FamilyChild> = {}): FamilyChild => ({
  id: 'pip', nickname: 'Pip', mascot: 'fox', year: 3, scanDay: 'FRIDAY', words: [], wordsAddedOn: null, choosing: false,
  storyWeeks: 5, stopsAt: null, topic: null, ...over,
})
const NONE = { skills: { strands: [], got: 0, total: 29, testSize: 8 }, mistakes: [] }
const FAMILY: Family = {
  owned: { reminderEmail: null, name: null, helpers: [], feedback: [] }, children: [child(), child({ id: 'zig', nickname: 'Ziggy', mascot: 'owl', year: 6, scanDay: 'MONDAY' })],
  devices: [], voiceReady: true, voiceCharacters: 1200, voiceLimit: 200000,
}

function open(path: string, over: Partial<Record<keyof FamilyApi, unknown>> = {}, family = FAMILY, onSignOut = vi.fn()) {
  const api = {
    family: vi.fn().mockResolvedValue(family),
    progress: vi.fn().mockResolvedValue({ need: 0, got: 0, shiny: 0, days: [], mistakes: [], maths: NONE, grammar: NONE, papers: [], reading: { read: 0, finished: 0, weeksLeft: 5, skills: [], mistakes: [] } }),
    praise: vi.fn().mockResolvedValue([]),
    coparent: vi.fn().mockResolvedValue({ choices: [], links: [], people: [] }),
    addWords: vi.fn().mockResolvedValue(family),
    ...over,
  } as unknown as FamilyApi
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <FamilyContext.Provider value={api}>
        <MemoryRouter initialEntries={[path]}><Routes><Route path="/grown-ups/*" element={<Pages onSignOut={onSignOut} />} /></Routes></MemoryRouter>
      </FamilyContext.Provider>
    </QueryClientProvider>,
  )
  return { api, onSignOut }
}
// jsdom has neither.
beforeEach(() => { Object.assign(URL, { createObjectURL: () => 'blob:photo', revokeObjectURL: () => undefined }) })
afterEach(() => {
  localStorage.clear()
  sessionStorage.clear()
})

describe('scanning the week’s words', () => {
  const photo = async () => userEvent.upload(await screen.findByLabelText('Photo of the spelling book'), new File(['x'], 'book.jpg', { type: 'image/jpeg' }))

  it('adds clear words without asking anything', async () => {
    const { api } = open('/grown-ups/scan', { scan: vi.fn().mockResolvedValue([{ text: 'unhappy', check: false }, { text: 'disappear', check: false }]) })
    await photo()
    expect(await screen.findByText('Added 2 words for Pip.')).toBeInTheDocument()
    expect(api.addWords).toHaveBeenCalledWith('pip', ['unhappy', 'disappear'])
    expect(screen.queryByLabelText('Word 1')).not.toBeInTheDocument()
  })

  it('asks only about the doubtful ones, then keeps the order of the page', async () => {
    const { api } = open('/grown-ups/scan', {
      scan: vi.fn().mockResolvedValue([{ text: 'disapear', check: true }, { text: 'unhappy', check: false }, { text: 'xyz', check: true }]),
    })
    await photo()
    expect(await screen.findByRole('heading', { name: 'Just 2 words to check' })).toBeInTheDocument()
    await waitFor(() => expect(api.addWords).toHaveBeenCalledWith('pip', ['unhappy']))
    expect(screen.getAllByText('Not sure about this one. Is it right?')).toHaveLength(2)
    const doubtful = screen.getByLabelText('Word 1')
    await userEvent.clear(doubtful)
    await userEvent.type(doubtful, 'disappear')
    expect(screen.getAllByText(/Not sure about this one/)).toHaveLength(1)
    await userEvent.click(screen.getByRole('button', { name: 'Remove word 2' }))
    await userEvent.click(screen.getByRole('button', { name: 'Give Pip 2 words' }))
    await waitFor(() => expect(api.addWords).toHaveBeenLastCalledWith('pip', ['disappear', 'unhappy']))
    expect(await screen.findByText('Added 2 words for Pip.')).toBeInTheDocument()
  })

  it('leaves the doubtful ones out when asked, keeping the rest', async () => {
    const { api } = open('/grown-ups/scan', { scan: vi.fn().mockResolvedValue([{ text: 'unhappy', check: false }, { text: 'xyz', check: true }]) })
    await photo()
    await userEvent.click(await screen.findByRole('button', { name: 'Leave this out' }))
    expect(api.addWords).toHaveBeenCalledTimes(1)
    expect(await screen.findByText('Added 1 word for Pip.')).toBeInTheDocument()
  })

  it('puts the words in the form when they could not be added', async () => {
    const addWords = vi.fn().mockRejectedValueOnce(new Error('down')).mockResolvedValue(FAMILY)
    open('/grown-ups/scan', { addWords, scan: vi.fn().mockResolvedValue([{ text: 'unhappy', check: false }]) })
    await photo()
    expect(await screen.findByLabelText('Word 1')).toHaveValue('unhappy')
    expect(screen.getByRole('alert')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Give Pip 1 word' }))
    await waitFor(() => expect(addWords).toHaveBeenLastCalledWith('pip', ['unhappy']))
    expect(await screen.findByText('Added 1 word for Pip.')).toBeInTheDocument()
  })

  it('changes the words a child already has', async () => {
    const { api } = open('/grown-ups/scan', {}, { ...FAMILY, children: [child({ words: [word(), word({ id: 'yacht', text: 'yacht' })], wordsAddedOn: '2027-01-08' })] })
    await userEvent.click(await screen.findByRole('button', { name: 'Change these words' }))
    expect(screen.getByLabelText('Word 1')).toHaveValue('minute')
    await userEvent.click(screen.getByRole('button', { name: 'Remove word 1' }))
    await userEvent.click(screen.getByRole('button', { name: 'Give Pip 1 word' }))
    await waitFor(() => expect(api.addWords).toHaveBeenCalledWith('pip', ['yacht']))
  })

  it('asks for another photo when no words could be read, until one is', async () => {
    open('/grown-ups/scan', { scan: vi.fn().mockResolvedValueOnce([]).mockResolvedValue([{ text: 'unhappy', check: false }]) })
    await photo()
    expect(await screen.findByRole('alert')).toHaveTextContent('No spelling words could be read')
    await photo()
    expect(await screen.findByText('Added 1 word for Pip.')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('takes typed words, with Enter starting the next one', async () => {
    const { api } = open('/grown-ups/scan')
    await userEvent.click(await screen.findByRole('button', { name: 'Ziggy' }))
    await userEvent.click(screen.getByRole('button', { name: 'Type them in' }))
    await userEvent.type(screen.getByLabelText('Word 1'), 'yacht{Enter}')
    await userEvent.type(screen.getByLabelText('Word 2'), 'rhythm')
    await userEvent.click(screen.getByRole('button', { name: 'Give Ziggy 2 words' }))
    await waitFor(() => expect(api.addWords).toHaveBeenCalledWith('zig', ['yacht', 'rhythm']))
  })

  it('stays on one child while their photo is read, and never carries words to the other', async () => {
    let answer: (words: unknown) => void = () => undefined
    open('/grown-ups/scan', { scan: vi.fn(() => new Promise((resolve) => { answer = resolve })) })
    await photo()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Ziggy' })).toBeDisabled())
    answer([{ text: 'xyz', check: true }])
    await screen.findByLabelText('Word 1')
    await userEvent.click(screen.getByRole('button', { name: 'Ziggy' }))
    expect(screen.queryByLabelText('Word 1')).not.toBeInTheDocument()
  })
})

describe('setting up', () => {
  it('starts with adding a child, who chooses their own pictures later', async () => {
    const { api } = open('/grown-ups', { addChild: vi.fn().mockResolvedValue(FAMILY) }, { ...FAMILY, children: [] })
    const add = await screen.findByRole('button', { name: 'Add child' })
    expect(add).toBeDisabled()
    await userEvent.type(screen.getByLabelText(/Nickname/), 'Pip')
    await userEvent.selectOptions(screen.getByLabelText('School year'), '6')
    expect(screen.getByText(/They choose their own three secret pictures/)).toBeInTheDocument()
    await userEvent.click(add)
    await waitFor(() => expect(api.addChild).toHaveBeenCalledWith({
      nickname: 'Pip', mascot: 'fox', year: 6, scanDay: 'MONDAY', stopsAt: null,
    }))
  })

  it('lets a child who has forgotten their pictures choose new ones', async () => {
    const choosing = { ...FAMILY, children: [child({ choosing: true }), FAMILY.children[1]] }
    const { api } = open('/grown-ups/settings', { forgetPictures: vi.fn().mockResolvedValue(choosing) })
    await userEvent.click(await screen.findByRole('button', { name: 'Change Pip' }))
    await userEvent.click(screen.getByRole('button', { name: 'Let Pip choose new secret pictures' }))
    expect(await screen.findByText(/Pip will choose their own three secret pictures/)).toBeInTheDocument()
    expect(api.forgetPictures).toHaveBeenCalledWith('pip')
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }))
    expect(screen.getByText(/Hasn’t chosen secret pictures yet/)).toBeInTheDocument()
  })

  it('changes a child’s year', async () => {
    const { api } = open('/grown-ups/settings', { changeChild: vi.fn().mockResolvedValue(FAMILY) })
    await userEvent.click(await screen.findByRole('button', { name: 'Change Pip' }))
    await userEvent.selectOptions(screen.getByLabelText('School year'), '4')
    await userEvent.click(within(screen.getByLabelText('School year').closest('form')!).getByRole('button', { name: 'Save' }))
    await waitFor(() => expect(api.changeChild).toHaveBeenCalledWith('pip', expect.objectContaining({ year: 4 })))
  })

  it('leaves the laptop ready for a child, with the grown-up and any earlier child signed out', async () => {
    sessionStorage.setItem('brainwave.child', 'someone')
    const { onSignOut } = open('/grown-ups/settings', { addDevice: vi.fn().mockResolvedValue({ token: 'laptop' }) })
    await userEvent.type(await screen.findByLabelText(/Set up the laptop/), 'Kitchen')
    await userEvent.click(screen.getByRole('button', { name: 'Set up this laptop' }))
    await waitFor(() => expect(onSignOut).toHaveBeenCalled())
    expect(localStorage.getItem('brainwave.laptop')).toBe('laptop')
    expect(sessionStorage.getItem('brainwave.child')).toBeNull()
  })
})

it('offers to leave out an extra word, but only to show a school one', async () => {
  const checkWord = vi.fn().mockResolvedValue([])
  open('/grown-ups/check', {
    wordsToCheck: vi.fn().mockResolvedValue([
      word({ problem: 'A child said this sounded wrong.' }), word({ id: 'sow', text: 'sow', source: 'EXTRA', problem: 'Two ways to say it' }),
    ]),
    checkWord,
  })
  const rows = await screen.findAllByRole('listitem')
  expect(within(rows[0]).queryByRole('button', { name: 'Leave this word out' })).not.toBeInTheDocument()
  expect(within(rows[0]).getByRole('button', { name: 'Show it, don’t say it' })).toBeInTheDocument()
  await userEvent.click(within(rows[1]).getByRole('button', { name: 'Leave this word out' }))
  await waitFor(() => expect(checkWord).toHaveBeenCalledWith('sow', { verdict: 'LEAVE_OUT' }))
})

it('shows how a child is getting on with maths and reading, fractions and all', async () => {
  const skill = { key: 'k', name: 'Adding fractions', notepad: false, state: 'GOT' as const, started: true }
  open('/grown-ups/progress', {
    progress: vi.fn().mockResolvedValue({
      need: 1, got: 2, shiny: 0, days: [{ day: '2026-12-29', answers: 8, right: 6, points: 60 }], mistakes: [],
      maths: {
        skills: { strands: [{ name: 'Fractions', skills: [skill, { ...skill, key: 'z', name: 'Never tried', state: 'NEED', started: false }] }], got: 1, total: 29, testSize: 8 },
        mistakes: [{ skill: 'Adding fractions', question: '{1/5} + {2/5} = ?', typed: null, answer: '{3/5}', day: '2026-12-29', rightSince: false }],
      },
      grammar: NONE, papers: [], reading: {
        read: 1, finished: 0, weeksLeft: 2, skills: [{ name: 'Prove it', asked: 4, right: 3 }],
        mistakes: [{ story: 'The Kite', skill: 'Prove it', question: 'Which sentence shows it?', typed: null, answer: 'Up it went.', day: '2026-12-29', rightSince: true }],
      },
    }),
  })
  expect(await screen.findByText(/Maths: 1 of 29 skills known/)).toBeInTheDocument()
  expect(screen.getByRole('listitem')).toHaveTextContent('Adding fractions Got it')
  const row = screen.getByRole('row', { name: /Adding fractions/ })
  expect(row).toHaveTextContent('1/5 + 2/5 = ?')
  expect(row).toHaveTextContent('No answer')
  expect(screen.getByText(/Reading: 1 story read, 0 with every question right/)).toBeInTheDocument()
  expect(screen.getByRole('row', { name: 'Prove it 4 3' })).toBeInTheDocument()
  expect(screen.getByRole('row', { name: /The Kite.*No answer Up it went\..*Yes/ })).toBeInTheDocument()
})

describe('signing in', () => {
  const gate = () => render(<MemoryRouter initialEntries={['/grown-ups/scan']}><Gate /></MemoryRouter>)

  it('waits to be asked, and comes back to the page that was wanted', async () => {
    const loginWithRedirect = vi.fn()
    auth.current = { isLoading: false, isAuthenticated: false, loginWithRedirect }
    gate()
    expect(loginWithRedirect).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
    expect(loginWithRedirect).toHaveBeenCalledWith({ appState: { returnTo: '/grown-ups/scan' } })
  })

  it('says which account was refused, and lets them change it', async () => {
    const logout = vi.fn()
    auth.current = { isLoading: false, isAuthenticated: true, user: { email: 'wrong@example.com' }, logout, getAccessTokenSilently: async () => 'token' }
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{"message":"No"}', { status: 403 })))
    gate()
    expect(await screen.findByRole('heading', { name: 'This account can’t open this game' }, { timeout: 4000 })).toBeInTheDocument()
    expect(screen.getByText('wrong@example.com')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }))
    expect(logout).toHaveBeenCalled()
    vi.unstubAllGlobals()
  })
})

describe('stories', () => {
  const listed = (over: Partial<ListedStory> = {}): ListedStory => ({
    id: 'kite', band: '3-4', title: 'The Kite', about: 'A kite that will not fly.', from: 'A new story', status: 'APPROVED', ...over,
  })
  const whole = (story: ListedStory, leftOut = false, note: string | null = null): WholeStory => ({
    story, note, verse: false, paragraphs: [['The kite fell.', 'Up it went.']],
    questions: [
      { number: 1, skill: 'Find it', ask: 'CHOICE', text: 'What fell?', choices: ['the kite', 'the hat'], answers: ['the kite'], evidence: [0], because: 'It says so.', leftOut },
      { number: 2, skill: 'Prove it', ask: 'SENTENCE', text: 'Which sentence shows it flew?', choices: [], answers: [], evidence: [1], because: 'It went up.', leftOut: false },
    ],
  })
  const calls = (story = listed(), note: string | null = null) => ({
    stories: vi.fn().mockResolvedValue([listed(), listed({ id: 'gate', title: 'The Gate', status: 'WAITING' }), listed({ id: 'old', title: 'The Old One', status: 'LEFT_OUT' })]),
    story: vi.fn().mockResolvedValue(whole(story, false, note)),
    decideStory: vi.fn(async (_: string, status: ListedStory['status']) => whole({ ...story, status })),
    takeOutQuestion: vi.fn(async (_: string, _number: number, leftOut: boolean) => whole(story, leftOut)),
  })

  it('lists them by what the check decided, and asks for nothing', async () => {
    open('/grown-ups/stories', calls())
    expect(await screen.findByRole('heading', { name: 'In the game (1)' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Being checked (1)' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Left out (1)' })).toBeInTheDocument()
    expect(screen.getByText(/there’s nothing you need to do/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Stories' })).toBeInTheDocument()
  })

  it('shows the answers and where they are, and leaves a story out', async () => {
    const { api } = open('/grown-ups/stories/kite', calls())
    expect(await screen.findByText('the kite')).toHaveProperty('tagName', 'B')
    await userEvent.click(screen.getAllByRole('button', { name: 'Show where' })[0])
    expect(screen.getByText('The kite fell.')).toHaveClass('bw-story__evidence')
    expect(screen.queryByRole('button', { name: 'Put it in the game' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Leave it out' }))
    expect(api.decideStory).toHaveBeenCalledWith('kite', 'LEFT_OUT')
    expect(await screen.findByRole('button', { name: 'Put it in the game' })).toBeInTheDocument()
  })

  it('says why the check left one out, and lets a grown-up disagree', async () => {
    const { api } = open('/grown-ups/stories/kite', calls(listed({ status: 'LEFT_OUT' }), 'It is too sad.'))
    expect(await screen.findByText('It is too sad.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Put it in the game' }))
    expect(api.decideStory).toHaveBeenCalledWith('kite', 'APPROVED')
  })

  it('takes a question out and puts it back', async () => {
    const { api } = open('/grown-ups/stories/kite', calls())
    await userEvent.click((await screen.findAllByRole('button', { name: 'Take this question out' }))[0])
    expect(api.takeOutQuestion).toHaveBeenCalledWith('kite', 1, true)
    await userEvent.click(await screen.findByRole('button', { name: 'Put this question back' }))
    expect(api.takeOutQuestion).toHaveBeenLastCalledWith('kite', 1, false)
  })
})

describe('trying the game as a child', () => {
  it('opens the game on a copy, with the child’s token and nothing else changed', async () => {
    const { api } = open('/grown-ups', { tryAs: vi.fn().mockResolvedValue({ token: 'trying' }) })
    await userEvent.click(await screen.findByRole('button', { name: 'See what Pip sees' }))
    await waitFor(() => expect(sessionStorage.getItem('brainwave.child')).toBe('trying'))
    expect(api.tryAs).toHaveBeenCalledWith('pip')
    expect(localStorage.getItem('brainwave.laptop')).toBeNull()
  })

  it('saves everything held about them as a file with their name', async () => {
    const saved: string[] = []
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function save(this: HTMLAnchorElement) { saved.push(this.download) })
    open('/grown-ups', { download: vi.fn().mockResolvedValue(new Blob(['zip'])) })
    await userEvent.click(await screen.findByRole('button', { name: 'Download Pip’s data' }))
    await waitFor(() => expect(saved).toEqual(['Pip.zip']))
    click.mockRestore()
  })
})

describe('choosing what comes next', () => {
  const CURRICULUM: Curriculum = {
    spelling: [{ key: 'dis', name: 'Words that start with dis', met: 4, got: 3 }],
    maths: { got: 1, total: 2, testSize: 8, strands: [{ name: 'Fractions', skills: [
      { key: 'y3-shaded', name: 'Fractions of a shape', notepad: false, state: 'GOT', started: true },
      { key: 'y3-equal', name: 'Fractions that are the same', notepad: false, state: 'NEED', started: false },
    ] }] },
    grammar: NONE.skills, reading: [{ name: 'Find it', asked: 0, right: 0 }],
  }

  it('shows everything in the curriculum, and sets one thing as next', async () => {
    const chosen = { ...FAMILY, children: [child({ topic: { subject: 'MATHS', key: 'y3-equal', name: 'Fractions that are the same' } })] }
    const { api } = open('/grown-ups/curriculum', { curriculum: vi.fn().mockResolvedValue(CURRICULUM), setTopic: vi.fn().mockResolvedValue(chosen) })
    expect(await screen.findByText('3 of 4')).toBeInTheDocument()
    expect(screen.getByText('Known')).toBeInTheDocument()
    expect(screen.getByText('The game is choosing what comes next.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Set Fractions that are the same as next' }))
    expect(api.setTopic).toHaveBeenCalledWith('pip', { subject: 'MATHS', key: 'y3-equal' })
    expect(await screen.findByRole('button', { name: 'Let the game choose' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Let the game choose' }))
    expect(api.setTopic).toHaveBeenLastCalledWith('pip', null)
  })
})

it('links each skill to the film a child sees about it', async () => {
  const curriculum: Curriculum = {
    spelling: [], maths: NONE.skills, reading: [],
    grammar: { got: 0, total: 1, testSize: 8, strands: [{ name: 'Kinds of word', skills: [{ key: 'g3-verbs', name: 'Verbs', notepad: false, state: 'NEED', started: false }] }] },
  }
  open('/grown-ups/curriculum', { curriculum: vi.fn().mockResolvedValue(curriculum) })
  await userEvent.click(await screen.findByRole('link', { name: 'Watch a film about Verbs' }))
  expect(await screen.findByRole('heading', { name: filmOf('g3-verbs')!.title })).toBeInTheDocument()
  expect(screen.getByRole('heading', { name: 'More examples' })).toBeInTheDocument()
})

it('sets a finishing time', async () => {
  const { api } = open('/grown-ups/settings', { changeChild: vi.fn().mockResolvedValue(FAMILY) })
  await userEvent.click(await screen.findByRole('button', { name: 'Change Pip' }))
  await userEvent.selectOptions(screen.getByLabelText(/Stop playing at/), '19:30')
  await userEvent.click(screen.getAllByRole('button', { name: 'Save' })[0])
  expect(api.changeChild).toHaveBeenCalledWith('pip', expect.objectContaining({ stopsAt: '19:30' }))
})

describe('other grown-ups', () => {
  const alex = { id: 'h1', name: 'Alex', email: 'alex@example.com', emailedOn: null, seenOn: null }
  const owned = { reminderEmail: null, name: 'Robin', helpers: [alex], feedback: [{ name: 'Alex', text: 'More maths please.', day: '2026-12-31' }] }

  it('lets one in, signed with the name used last time', async () => {
    const addHelper = vi.fn().mockResolvedValue(FAMILY)
    open('/grown-ups/settings', { addHelper }, { ...FAMILY, owned })
    expect(await screen.findByText('More maths please.')).toBeInTheDocument()
    expect(screen.getByText(/The email wasn’t sent. Hasn’t signed in yet/)).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Their name'), 'Sam')
    await userEvent.type(screen.getByLabelText('The email address they use for CoParent'), 'sam@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Add and email them' }))
    expect(addHelper).toHaveBeenCalledWith({ name: 'Sam', email: 'sam@example.com', from: 'Robin' })
  })

  it('asks before removing one', async () => {
    const removeHelper = vi.fn().mockResolvedValue(FAMILY)
    open('/grown-ups/settings', { removeHelper }, { ...FAMILY, owned })
    await userEvent.click(await screen.findByRole('button', { name: 'Remove Alex' }))
    expect(removeHelper).not.toHaveBeenCalled()
    await userEvent.click(screen.getByRole('button', { name: 'Yes, remove Alex' }))
    expect(removeHelper).toHaveBeenCalledWith('h1')
  })

  it('does not offer a helper what only the owner can do', async () => {
    open('/grown-ups/settings', {}, { ...FAMILY, owned: null })
    await userEvent.click(await screen.findByRole('button', { name: 'Change Pip' }))
    expect(screen.getByRole('button', { name: 'Let Pip choose new secret pictures' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Set up this laptop' })).toBeInTheDocument()
    for (const name of ['Add a child', 'Remove Pip', 'Add and email them']) expect(screen.queryByRole('button', { name })).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: 'Weekly reminder' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: 'Progress' }))
    expect(await screen.findByRole('button', { name: 'See what Pip sees' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Download Pip’s data' })).not.toBeInTheDocument()
  })

  it('takes a helper’s feedback on the Help page, and asks the owner for none', async () => {
    const sendFeedback = vi.fn().mockResolvedValue(undefined)
    open('/grown-ups/help', { sendFeedback }, { ...FAMILY, owned: null })
    await userEvent.type(await screen.findByLabelText(/What works/), 'It’s great')
    await userEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByText('Sent. Thank you.')).toBeInTheDocument()
    expect(sendFeedback).toHaveBeenCalledWith('It’s great')
    expect(screen.getByText('When they forget their pictures')).toBeInTheDocument()
  })
})

it('sends a child a well done, and shows whether earlier ones were seen', async () => {
  const sendPraise = vi.fn().mockResolvedValue([{ text: 'Well done, Pip!', signed: 'Grandma', seenOn: null }])
  open('/grown-ups', { sendPraise, praise: vi.fn().mockResolvedValue([{ text: 'Keep going!', signed: 'Alex', seenOn: '2026-12-30' }]) })
  expect(await screen.findByText('Seen Wed 30 Dec')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Write a message' }))
  await userEvent.click(screen.getByRole('button', { name: 'Well done, Pip!' }))
  await userEvent.type(screen.getByLabelText('Sign it as Pip knows you'), 'Grandma')
  await userEvent.click(screen.getByRole('button', { name: 'Send' }))
  expect(sendPraise).toHaveBeenCalledWith('pip', 'Well done, Pip!', 'Grandma')
  expect(await screen.findByText('Not seen yet')).toBeInTheDocument()
})

describe('showing progress in CoParent', () => {
  const choices = [{ id: 'c1', name: 'Robin' }, { id: 'c2', name: 'Sam' }]
  const panel = async () => within((await screen.findByRole('heading', { name: 'Show progress in CoParent' })).closest('section')!)

  it('links a child, offers each CoParent child once, and unlinks', async () => {
    const linkCoparent = vi.fn()
      .mockResolvedValueOnce({ choices, links: [{ childId: 'pip', coparentChildId: 'c1' }], people: [] })
      .mockResolvedValueOnce({ choices, links: [], people: [] })
    open('/grown-ups/settings', { coparent: vi.fn().mockResolvedValue({ choices, links: [], people: [] }), linkCoparent })
    const pip = (await panel()).getByLabelText('Pip is')
    await userEvent.selectOptions(pip, 'Robin')
    expect(linkCoparent).toHaveBeenLastCalledWith('pip', 'c1')
    expect(await screen.findByText('Saved.')).toBeInTheDocument()
    expect(pip).toHaveValue('c1')
    expect(within((await panel()).getByLabelText('Ziggy is')).queryByRole('option', { name: 'Robin' })).not.toBeInTheDocument()
    await userEvent.selectOptions(pip, 'Not shown in CoParent')
    expect(linkCoparent).toHaveBeenLastCalledWith('pip', null)
    await waitFor(() => expect(pip).toHaveValue(''))
  })

  it('still lets a child be unlinked when CoParent no longer has them', async () => {
    open('/grown-ups/settings', { coparent: vi.fn().mockResolvedValue({ choices: [], links: [{ childId: 'pip', coparentChildId: 'gone' }], people: [] }) })
    expect((await panel()).getByLabelText('Pip is')).toHaveDisplayValue('A child no longer in CoParent')
  })

  it('says why a link was refused', async () => {
    open('/grown-ups/settings', { coparent: vi.fn().mockResolvedValue({ choices, links: [], people: [] }), linkCoparent: vi.fn().mockRejectedValue(new Error('down')) })
    await userEvent.selectOptions((await panel()).getByLabelText('Pip is'), 'Robin')
    expect(await screen.findByRole('alert')).toBeInTheDocument()
  })

  it('is left out for a helper, and for an owner with nobody in CoParent', async () => {
    const { api } = open('/grown-ups/settings', {}, { ...FAMILY, owned: null })
    expect(await screen.findByRole('heading', { name: 'Children' })).toBeInTheDocument()
    expect(api.coparent).not.toHaveBeenCalled()
    open('/grown-ups/settings')
    await waitFor(() => expect(screen.queryByRole('heading', { name: 'Show progress in CoParent' })).not.toBeInTheDocument())
  })
})

it('suggests people from CoParent as helpers, and fills in the name of the one chosen', async () => {
  const people = [{ name: 'Robin Taylor', email: 'robin@example.com' }, { name: 'Pat Morgan', email: 'pat@example.com' }]
  const helper = { id: 'h', name: 'Robin', email: 'robin@example.com', emailedOn: null, seenOn: null }
  open('/grown-ups/settings', { coparent: vi.fn().mockResolvedValue({ choices: [], links: [], people }) }, { ...FAMILY, owned: { ...FAMILY.owned!, helpers: [helper] } })
  const email = await screen.findByLabelText('The email address they use for CoParent')
  await waitFor(() => expect(document.querySelectorAll('#bw-coparent-people option')).toHaveLength(1))
  expect(email).toHaveAttribute('list', 'bw-coparent-people')
  await userEvent.type(email, 'pat@example.com')
  expect(screen.getByLabelText('Their name')).toHaveValue('Pat')

  // A name already typed is left alone.
  await userEvent.clear(email)
  await userEvent.clear(screen.getByLabelText('Their name'))
  await userEvent.type(screen.getByLabelText('Their name'), 'Grandma')
  await userEvent.type(email, 'pat@example.com')
  expect(screen.getByLabelText('Their name')).toHaveValue('Grandma')
})
