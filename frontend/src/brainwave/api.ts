import type {
  Album, Answered, ChildDetails, Family, FamilyWord, Focus, Home, ListedStory, MathsAnswered, MathsOverview,
  MathsRound, Player, Progress, ReadingAnswered, ReadingOverview, ReadingRound, ReadWord, RoundKind, RoundView,
  StoryStatus, WholeStory,
} from './types'

export class BrainwaveError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

async function request(path: string, init: RequestInit): Promise<Response> {
  const response = await fetch(`/api/brainwave${path}`, init)
  if (response.ok) return response
  let message = 'Something went wrong. Try again in a minute.'
  try {
    message = (await response.json() as { message?: string }).message || message
  } catch {
    // Not JSON, such as a gateway's page: the plain sentence above is all there is to say.
  }
  throw new BrainwaveError(response.status, message)
}

/** Calls that all carry the same credential, whatever kind it is. */
function caller(credential: () => Promise<Record<string, string>>, onRefused?: () => void) {
  async function call(path: string, method = 'GET', body?: unknown): Promise<Response> {
    const headers = new Headers(await credential())
    const form = body instanceof FormData
    if (body !== undefined && !form) headers.set('Content-Type', 'application/json')
    try {
      return await request(path, {
        method, headers, body: body === undefined ? undefined : form ? body : JSON.stringify(body),
      })
    } catch (error) {
      if (error instanceof BrainwaveError && error.status === 401) onRefused?.()
      throw error
    }
  }
  return {
    call,
    json: async <T>(path: string, method?: string, body?: unknown): Promise<T> =>
      await (await call(path, method, body)).json() as T,
  }
}

/**
 * What a child's laptop can call. The token is a laptop's until a child signs in, then the
 * child's. `onRefused` runs when the server no longer knows it.
 */
export function createPlayApi(token: string, onRefused: () => void) {
  const { call, json } = caller(async () => ({ 'X-Brainwave-Session': token }), onRefused)
  /** The round being played, or null when there is none. */
  const maybe = async <T>(path: string) => {
    const response = await call(path)
    return response.status === 204 ? null : await response.json() as T
  }
  return {
    who: () => json<Player[]>('/play/who'),
    signIn: (childId: string, pictures: string[]) =>
      json<{ token: string }>('/play/sign-in', 'POST', { childId, pictures }),
    /** A child's own first choice of pictures. It signs them in too. */
    choosePictures: (childId: string, pictures: string[]) =>
      json<{ token: string }>('/play/pictures', 'POST', { childId, pictures }),
    signOut: async () => { await call('/play/sign-out', 'POST') },
    home: () => json<Home>('/play/home'),
    album: () => json<Album>('/play/album'),
    start: (kind: RoundKind, focus: Focus) => json<RoundView>('/play/rounds', 'POST', { kind, focus }),
    current: () => maybe<RoundView>('/play/rounds/current'),
    answer: (roundId: string, position: number, go: number, typed: string) =>
      json<Answered>('/play/answers', 'POST', { roundId, position, go, typed }),
    soundedWrong: (roundId: string, position: number) =>
      json<RoundView>('/play/wrong-sound', 'POST', { roundId, position }),
    clip: async (file: string) => (await call(`/play/clips/${encodeURIComponent(file)}`)).blob(),
    maths: () => json<MathsOverview>('/play/maths'),
    startMaths: (kind: RoundKind, skill?: string) => json<MathsRound>('/play/maths/rounds', 'POST', { kind, skill }),
    currentMaths: () => maybe<MathsRound>('/play/maths/rounds/current'),
    /** `typed` is null to be shown how it is done, or to skip it in a test. */
    answerMaths: (roundId: string, position: number, go: number, typed: string | null) =>
      json<MathsAnswered>('/play/maths/answers', 'POST', { roundId, position, go, typed, showMe: typed === null }),
    reading: () => json<ReadingOverview>('/play/reading'),
    /** Opens the story chosen, or the one to read next. */
    startReading: (story?: string) => json<ReadingRound>('/play/reading/rounds', 'POST', { story }),
    currentReading: () => maybe<ReadingRound>('/play/reading/rounds/current'),
    /** `typed` is a choice, a word, or a sentence's number. It is null to be shown the answer. */
    answerReading: (roundId: string, position: number, go: number, typed: string | null) =>
      json<ReadingAnswered>('/play/reading/answers', 'POST', { roundId, position, go, typed, showMe: typed === null }),
  }
}
export type PlayApi = ReturnType<typeof createPlayApi>

/** The grown-ups' calls, with their Auth0 token. */
export function createFamilyApi(getToken: () => Promise<string>) {
  const { call, json } = caller(async () => ({ Authorization: `Bearer ${await getToken()}` }))
  const child = (id: string) => `/family/children/${encodeURIComponent(id)}`
  const story = (id: string) => `/family/stories/${encodeURIComponent(id)}`
  return {
    family: () => json<Family>('/family'),
    setReminder: (email: string) => json<Family>('/family/reminder', 'PUT', { email }),
    addChild: (details: ChildDetails) => json<Family>('/family/children', 'POST', details),
    changeChild: (id: string, details: ChildDetails) => json<Family>(child(id), 'PUT', details),
    removeChild: (id: string) => json<Family>(child(id), 'DELETE'),
    forgetPictures: (id: string) => json<Family>(`${child(id)}/pictures`, 'DELETE'),
    progress: (id: string) => json<Progress>(`${child(id)}/progress`),
    scan: (photo: Blob) => {
      const form = new FormData()
      form.append('photo', photo, 'words.jpg')
      return json<ReadWord[]>('/family/scan', 'POST', form)
    },
    addWords: (id: string, words: string[]) => json<Family>(`${child(id)}/words`, 'POST', { words }),
    wordsToCheck: () => json<FamilyWord[]>('/family/words'),
    checkWord: (id: string, change: { verdict: 'FINE' | 'NO_VOICE' | 'LEAVE_OUT' } | { sentence: string }) =>
      json<FamilyWord[]>(`/family/words/${encodeURIComponent(id)}`, 'PUT', change),
    clip: async (file: string) => (await call(`/family/clips/${encodeURIComponent(file)}`)).blob(),
    stories: () => json<ListedStory[]>('/family/stories'),
    story: (id: string) => json<WholeStory>(story(id)),
    decideStory: (id: string, status: StoryStatus) => json<WholeStory>(story(id), 'PUT', { status }),
    takeOutQuestion: (id: string, number: number, leftOut: boolean) =>
      json<WholeStory>(`${story(id)}/questions/${number}`, 'PUT', { leftOut }),
    addDevice: (label: string) => json<{ token: string }>('/family/devices', 'POST', { label }),
    removeDevice: (id: string) => json<Family>(`/family/devices/${encodeURIComponent(id)}`, 'DELETE'),
  }
}
export type FamilyApi = ReturnType<typeof createFamilyApi>
