import type {
  Album, Answered, ChildDetails, Course, Curriculum, Family, FamilyWord, Focus, Home, ListedStory, Paper, PaperKind,
  PapersOverview, Player, Praise, Progress, ReadingAnswered, ReadingOverview, ReadingRound, ReadWord, RoundKind, RoundView,
  CoparentLinks, SentPraise, SkillAnswered, SkillRound, SkillsOverview, StoryStatus, Topic, WholeStory,
} from './types'

export class BrainwaveError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

/** One more try when the server could not be reached or failed. A refusal would only be repeated. */
export const tryAgain = (failures: number, error: Error) =>
  failures < 1 && !(error instanceof BrainwaveError && error.status < 500)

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
    /** `pattern` fills the round with words of one kind. */
    start: (kind: RoundKind, focus: Focus, pattern?: string) =>
      json<RoundView>('/play/rounds', 'POST', { kind, focus, pattern }),
    current: () => maybe<RoundView>('/play/rounds/current'),
    answer: (roundId: string, position: number, go: number, typed: string) =>
      json<Answered>('/play/answers', 'POST', { roundId, position, go, typed }),
    soundedWrong: (roundId: string, position: number) =>
      json<RoundView>('/play/wrong-sound', 'POST', { roundId, position }),
    clip: async (file: string) => (await call(`/play/clips/${encodeURIComponent(file)}`)).blob(),
    skills: (course: Course) => json<SkillsOverview>(`/play/${course}`),
    startSkills: (course: Course, kind: RoundKind, skill?: string) =>
      json<SkillRound>(`/play/${course}/rounds`, 'POST', { kind, skill }),
    currentSkills: (course: Course) => maybe<SkillRound>(`/play/${course}/rounds/current`),
    /** `typed` is null to be shown how it is done, or to skip it in a test. */
    answerSkills: (course: Course, roundId: string, position: number, go: number, typed: string | null) =>
      json<SkillAnswered>(`/play/${course}/answers`, 'POST', { roundId, position, go, typed, showMe: typed === null }),
    reading: () => json<ReadingOverview>('/play/reading'),
    /** Opens the story chosen, or the one to read next. */
    startReading: (story?: string) => json<ReadingRound>('/play/reading/rounds', 'POST', { story }),
    currentReading: () => maybe<ReadingRound>('/play/reading/rounds/current'),
    /** `typed` is a choice, a word, or a sentence's number. It is null to be shown the answer. */
    answerReading: (roundId: string, position: number, go: number, typed: string | null) =>
      json<ReadingAnswered>('/play/reading/answers', 'POST', { roundId, position, go, typed, showMe: typed === null }),
    papers: () => json<PapersOverview>('/play/papers'),
    startPaper: (kind: PaperKind, full: boolean) => json<Paper>('/play/papers', 'POST', { kind, full }),
    currentPaper: () => maybe<Paper>('/play/papers/current'),
    pastPaper: (id: string) => json<Paper>(`/play/papers/${encodeURIComponent(id)}`),
    /** Keeps an answer, which can be changed until the end. */
    answerPaper: async (id: string, position: number, typed: string) => {
      await call(`/play/papers/${encodeURIComponent(id)}/answers`, 'PUT', { position, typed })
    },
    praise: () => json<Praise[]>('/play/praise'),
    praiseSeen: async (id: string) => { await call(`/play/praise/${encodeURIComponent(id)}/seen`, 'POST') },
    finishPaper: (id: string) => json<Paper>(`/play/papers/${encodeURIComponent(id)}/finish`, 'POST'),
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
    curriculum: (id: string) => json<Curriculum>(`${child(id)}/curriculum`),
    /** Asks the child to practise this next. Null lets it go. */
    setTopic: (id: string, topic: Pick<Topic, 'subject' | 'key'> | null) =>
      json<Family>(`${child(id)}/topic`, 'PUT', topic ?? {}),
    /** A token to play as a copy of the child. */
    tryAs: (id: string) => json<{ token: string }>(`${child(id)}/try`, 'POST'),
    download: async (id: string) => (await call(`${child(id)}/download`)).blob(),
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
    praise: (id: string) => json<SentPraise[]>(`${child(id)}/praise`),
    sendPraise: (id: string, text: string, signed: string) => json<SentPraise[]>(`${child(id)}/praise`, 'POST', { text, signed }),
    addHelper: (helper: { name: string; email: string; from: string }) => json<Family>('/family/helpers', 'POST', helper),
    emailHelper: (id: string) => json<Family>(`/family/helpers/${encodeURIComponent(id)}/email`, 'POST'),
    removeHelper: (id: string) => json<Family>(`/family/helpers/${encodeURIComponent(id)}`, 'DELETE'),
    sendFeedback: async (text: string) => { await call('/family/feedback', 'POST', { text }) },
    /** Which child in CoParent each child is. */
    coparent: () => json<CoparentLinks>('/family/coparent'),
    linkCoparent: (id: string, coparentChildId: string | null) =>
      json<CoparentLinks>(`${child(id)}/coparent`, 'PUT', { coparentChildId }),
    addDevice: (label: string) => json<{ token: string }>('/family/devices', 'POST', { label }),
    removeDevice: (id: string) => json<Family>(`/family/devices/${encodeURIComponent(id)}`, 'DELETE'),
  }
}
export type FamilyApi = ReturnType<typeof createFamilyApi>
