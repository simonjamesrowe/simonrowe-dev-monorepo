import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import type { FamilyApi } from '../api'
import type { Family, FamilyChild, FamilyWord, ListedStory, WholeStory } from '../types'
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
  storyWeeks: 5, storiesWaiting: 0, ...over,
})
const FAMILY: Family = {
  reminderEmail: null, children: [child(), child({ id: 'zig', nickname: 'Ziggy', mascot: 'owl', year: 6, scanDay: 'MONDAY' })],
  devices: [], toCheck: 0, voiceReady: true, voiceCharacters: 1200, voiceLimit: 200000,
}

function open(path: string, over: Partial<Record<keyof FamilyApi, unknown>> = {}, family = FAMILY, onSignOut = vi.fn()) {
  const api = {
    family: vi.fn().mockResolvedValue(family),
    progress: vi.fn().mockResolvedValue({ need: 0, got: 0, shiny: 0, days: [], mistakes: [], maths: { skills: { strands: [], got: 0, total: 29, testSize: 8 }, mistakes: [] }, reading: { read: 0, finished: 0, weeksLeft: 5, skills: [], mistakes: [] } }),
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
  it('shows what was read, points at the doubtful one, and adds only what is confirmed', async () => {
    const { api } = open('/grown-ups/scan', {
      scan: vi.fn().mockResolvedValue([{ text: 'unhappy', check: false }, { text: 'disapear', check: true }]),
    })
    await userEvent.upload(await screen.findByLabelText('Photo of the spelling book'), new File(['x'], 'book.jpg', { type: 'image/jpeg' }))
    expect(await screen.findByText('Not sure about this one. Is it right?')).toBeInTheDocument()
    expect(api.addWords).not.toHaveBeenCalled()
    const doubtful = screen.getByLabelText('Word 2')
    await userEvent.clear(doubtful)
    await userEvent.type(doubtful, 'disappear')
    expect(screen.queryByText(/Not sure about this one/)).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Give Pip 2 words' }))
    await waitFor(() => expect(api.addWords).toHaveBeenCalledWith('pip', ['unhappy', 'disappear']))
    expect(await screen.findByText('Added 2 words for Pip.')).toBeInTheDocument()
  })

  it('asks for another photo when no words could be read, until one is', async () => {
    const scan = vi.fn().mockResolvedValueOnce([]).mockResolvedValue([{ text: 'unhappy', check: false }])
    open('/grown-ups/scan', { scan })
    const photo = () => userEvent.upload(screen.getByLabelText('Photo of the spelling book'), new File(['x'], 'book.jpg', { type: 'image/jpeg' }))
    await screen.findByLabelText('Photo of the spelling book')
    await photo()
    expect(await screen.findByRole('alert')).toHaveTextContent('No spelling words could be read')
    await photo()
    expect(await screen.findByLabelText('Word 1')).toHaveValue('unhappy')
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

  it('drops words read for one child when switching to the other', async () => {
    open('/grown-ups/scan', { scan: vi.fn().mockResolvedValue([{ text: 'unhappy', check: false }]) })
    await userEvent.upload(await screen.findByLabelText('Photo of the spelling book'), new File(['x'], 'book.jpg', { type: 'image/jpeg' }))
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
      nickname: 'Pip', mascot: 'fox', year: 6, scanDay: 'MONDAY',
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
      reading: {
        read: 1, finished: 0, weeksLeft: 2, skills: [{ name: 'Prove it', asked: 4, right: 3 }],
        mistakes: [{ story: 'The Kite', skill: 'Prove it', question: 'Which sentence shows it?', typed: null, answer: 'Up it went.', day: '2026-12-29', rightSince: true }],
      },
    }),
  })
  expect(await screen.findByText(/Maths: 1 of 29 skills known/)).toBeInTheDocument()
  expect(screen.getByRole('listitem')).toHaveTextContent('Adding fractions Got it')
  const row = screen.getByRole('row', { name: /Adding fractions/ })
  expect(row).toHaveTextContent('1/5 + 2/5 = ?')
  expect(row).toHaveTextContent('Shown how')
  expect(screen.getByText(/Reading: 1 story read, 0 with every question right/)).toBeInTheDocument()
  expect(screen.getByRole('row', { name: 'Prove it 4 3' })).toBeInTheDocument()
  expect(screen.getByRole('row', { name: /The Kite.*Asked to see it Up it went\..*Yes/ })).toBeInTheDocument()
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

  it('tells an account without the role that it cannot open the game', () => {
    auth.current = { isLoading: false, isAuthenticated: true, user: { 'https://simonrowe.dev/roles': ['MEALS_USER'] } }
    gate()
    expect(screen.getByText('This account can’t open this game.')).toBeInTheDocument()
  })
})

describe('reading stories first', () => {
  const listed = (over: Partial<ListedStory> = {}): ListedStory => ({
    id: 'kite', band: '3-4', title: 'The Kite', about: 'A kite that will not fly.', from: 'A new story', status: 'WAITING', ...over,
  })
  const whole = (story: ListedStory, leftOut = false): WholeStory => ({
    story, verse: false, paragraphs: [['The kite fell.', 'Up it went.']],
    questions: [
      { number: 1, skill: 'Find it', ask: 'CHOICE', text: 'What fell?', choices: ['the kite', 'the hat'], answers: ['the kite'], evidence: [0], because: 'It says so.', leftOut },
      { number: 2, skill: 'Prove it', ask: 'SENTENCE', text: 'Which sentence shows it flew?', choices: [], answers: [], evidence: [1], because: 'It went up.', leftOut: false },
    ],
  })
  const gate = listed({ id: 'gate', title: 'The Gate' })
  const calls = () => ({
    stories: vi.fn().mockResolvedValue([listed(), gate, listed({ id: 'old', title: 'The Old One', status: 'APPROVED' })]),
    story: vi.fn(async (id: string) => whole(id === 'kite' ? listed() : gate)),
    decideStory: vi.fn(async (_: string, status: ListedStory['status']) => whole(listed({ status }))),
    takeOutQuestion: vi.fn(async (_: string, _number: number, leftOut: boolean) => whole(listed(), leftOut)),
  })
  const short: Family = { ...FAMILY, children: [child({ storyWeeks: 1, storiesWaiting: 2 }), FAMILY.children[1]] }

  it('points at the page only while a child is short of stories and there are some to read', async () => {
    open('/grown-ups/stories', calls(), short)
    expect(await screen.findByRole('link', { name: 'Stories some need reading' })).toBeInTheDocument()
    expect(await screen.findByText(/has 1 week of new stories\. Approve some more/)).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Waiting for you (2)' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Open The Old One' })).toBeInTheDocument()
  })

  it('stays quiet when nothing is left to approve', async () => {
    open('/grown-ups/stories', calls(), { ...FAMILY, children: [child({ storyWeeks: 0, storiesWaiting: 0 })] })
    expect(await screen.findByRole('link', { name: 'Stories' })).toBeInTheDocument()
    expect(screen.queryByText(/Approve some more/)).not.toBeInTheDocument()
  })

  it('shows the answers and where they are, then approves it and opens the next', async () => {
    const { api } = open('/grown-ups/stories/kite', calls(), short)
    expect(await screen.findByText('the kite')).toHaveProperty('tagName', 'B')
    await userEvent.click(screen.getAllByRole('button', { name: 'Show where' })[0])
    expect(screen.getByText('The kite fell.')).toHaveClass('bw-story__evidence')
    await userEvent.click(await screen.findByRole('button', { name: 'Approve, then the next one' }))
    expect(api.decideStory).toHaveBeenCalledWith('kite', 'APPROVED')
    expect(await screen.findByRole('heading', { name: 'The Gate' })).toBeInTheDocument()
  })

  it('takes a question out and puts it back', async () => {
    const { api } = open('/grown-ups/stories/kite', calls(), short)
    await userEvent.click((await screen.findAllByRole('button', { name: 'Take this question out' }))[0])
    expect(api.takeOutQuestion).toHaveBeenCalledWith('kite', 1, true)
    await userEvent.click(await screen.findByRole('button', { name: 'Put this question back' }))
    expect(api.takeOutQuestion).toHaveBeenLastCalledWith('kite', 1, false)
  })
})
