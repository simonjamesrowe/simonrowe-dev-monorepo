import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { DashboardAdmin } from '../../src/pages/admin/DashboardAdmin'

vi.mock('../../src/services/dashboardApi', () => ({
  fetchUptime: vi.fn(),
  fetchVulnerabilities: vi.fn(),
  fetchContentFlow: vi.fn(),
  fetchLatency: vi.fn(),
  fetchThemes: vi.fn(),
}))

vi.mock('../../src/auth/useAuth', () => ({
  useAuth: vi.fn(),
}))

import {
  fetchContentFlow,
  fetchLatency,
  fetchThemes,
  fetchUptime,
  fetchVulnerabilities,
  type ContentFlowReport,
  type DayUptime,
  type LatencyReport,
  type RouteLatency,
  type ThemeReport,
  type UptimeReport,
  type VulnerabilityReport,
} from '../../src/services/dashboardApi'
import { useAuth } from '../../src/auth/useAuth'

const mockUptime = vi.mocked(fetchUptime)
const mockVulnerabilities = vi.mocked(fetchVulnerabilities)
const mockContent = vi.mocked(fetchContentFlow)
const mockLatency = vi.mocked(fetchLatency)
const mockThemes = vi.mocked(fetchThemes)
const getAccessToken = vi.fn().mockResolvedValue('test-token')

const DAYS = ['2026-11-24', '2026-11-25', '2026-11-26']

function day(date: string, overrides: Partial<DayUptime> = {}): DayUptime {
  return { date, probes: 1440, failures: 0, unprobedMinutes: 0, status: 'UP', lastFailure: null, ...overrides }
}

function uptime(overrides: Partial<UptimeReport> = {}): UptimeReport {
  return {
    probing: true,
    probingSince: '2026-11-24T00:00:00Z',
    timeZone: 'Europe/London',
    days: DAYS,
    targets: [
      {
        name: 'www',
        uptimePercent: 99.9967,
        probes: 4320,
        failures: 1,
        averageMillis: 210,
        days: [day(DAYS[0]), day(DAYS[1], { status: 'DEGRADED', failures: 1, lastFailure: 'HTTP 502' }), day(DAYS[2])],
      },
      {
        name: 'api',
        uptimePercent: 100,
        probes: 4320,
        failures: 0,
        averageMillis: 330,
        days: DAYS.map(date => day(date)),
      },
    ],
    incidents: {
      available: true,
      items: [{
        number: 306,
        title: 'Production heartbeat failing: logs: NOTHING received from the stack in 30m',
        openedAt: '2026-11-18T01:29:17Z',
        closedAt: '2026-11-18T17:31:55Z',
        url: 'https://github.com/simonjamesrowe/simonrowe-dev-monorepo/issues/306',
      }],
    },
    generatedAt: '2026-11-26T12:00:00Z',
    ...overrides,
  }
}

function vulnerabilities(overrides: Partial<VulnerabilityReport> = {}): VulnerabilityReport {
  return {
    status: 'OK',
    detail: null,
    projects: [
      { name: 'simonrowe-dev/backend-image', version: null, components: 99, critical: 1, high: 4, medium: 41, low: 88, unassigned: 0, suppressed: 0, riskScore: 325, lastBomImport: null },
      { name: 'simonrowe-dev/frontend', version: null, components: 642, critical: 0, high: 2, medium: 2, low: 1, unassigned: 0, suppressed: 3, riskScore: 7, lastBomImport: '2026-11-25T09:00:00Z' },
    ],
    trend: [
      { date: '2026-11-25', critical: 1, high: 9, medium: 40, low: 80 },
      { date: '2026-11-26', critical: 1, high: 6, medium: 43, low: 90 },
    ],
    generatedAt: '2026-11-26T12:00:00Z',
    ...overrides,
  }
}

function content(overrides: Partial<ContentFlowReport> = {}): ContentFlowReport {
  return {
    timeZone: 'Europe/London',
    weeks: [
      { weekStart: '2026-11-09', arrived: 70, summarised: 15, listened: 0, postsListened: 0 },
      { weekStart: '2026-11-16', arrived: 72, summarised: 18, listened: 6, postsListened: 0 },
      { weekStart: '2026-11-23', arrived: 84, summarised: 21, listened: 9, postsListened: 2 },
    ],
    // History starts mid-week on the 18th: the week of the 9th is unknown, not zero.
    listeningSince: '2026-11-18T08:00:00Z',
    generatedAt: '2026-11-26T12:00:00Z',
    ...overrides,
  }
}

const LATENCY_DAYS = ['2026-11-24', '2026-11-25', '2026-11-26']

function route(overrides: Partial<RouteLatency> = {}): RouteLatency {
  return {
    method: 'GET',
    uri: '/api/news',
    modelBacked: false,
    requests: 3000,
    errors: 0,
    meanMillis: 70,
    p50: 60,
    p95: 180,
    p99: 340,
    daily: LATENCY_DAYS.map((date, i) => ({ date, requests: 1000, p95: 170 + i * 5 })),
    trend: { direction: 'STEADY', changePercent: 4 },
    ...overrides,
  }
}

function latency(overrides: Partial<LatencyReport> = {}): LatencyReport {
  return {
    recording: true,
    since: '2026-11-24T00:00:00Z',
    timeZone: 'Europe/London',
    days: LATENCY_DAYS,
    overall: { requests: 3300, errors: 3, p95: 184 },
    routes: [
      route({
        method: 'POST', uri: '/api/news/{articleId}/summary', modelBacked: true, requests: 30,
        p50: 9200, p95: 31500, p99: 52000, trend: { direction: 'UNKNOWN', changePercent: null },
      }),
      route({
        uri: '/api/search', requests: 300, p95: 420, errors: 3,
        trend: { direction: 'SLOWER', changePercent: 31 },
        daily: [
          { date: LATENCY_DAYS[0], requests: 100, p95: 300 },
          { date: LATENCY_DAYS[1], requests: 0, p95: null },
          { date: LATENCY_DAYS[2], requests: 200, p95: 420 },
        ],
      }),
      route(),
    ],
    generatedAt: '2026-11-26T12:00:00Z',
    ...overrides,
  }
}

function themes(overrides: Partial<ThemeReport> = {}): ThemeReport {
  return {
    tagging: true,
    days: 30,
    listened: {
      total: 20,
      untagged: 2,
      themes: [
        { key: 'agents', label: 'AI agents & coding tools', articles: 11, topSources: ['Claude Blog', 'The Rundown AI'] },
        { key: 'java', label: 'Java & Spring', articles: 5, topSources: ['Spring Blog'] },
        { key: 'other', label: 'Other', articles: 2, topSources: [] },
      ],
    },
    summarised: {
      total: 60,
      untagged: 0,
      themes: [{ key: 'models', label: 'Models & releases', articles: 30, topSources: ['OpenAI'] }],
    },
    generatedAt: '2026-11-28T12:00:00Z',
    ...overrides,
  }
}

describe('DashboardAdmin', () => {
  beforeEach(() => {
    mockUptime.mockReset().mockResolvedValue(uptime())
    mockVulnerabilities.mockReset().mockResolvedValue(vulnerabilities())
    mockContent.mockReset().mockResolvedValue(content())
    mockLatency.mockReset().mockResolvedValue(latency())
    mockThemes.mockReset().mockResolvedValue(themes())
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    vi.mocked(useAuth).mockReturnValue({ getAccessToken } as any)
  })

  it('shows the headline figures from each panel', async () => {
    render(<DashboardAdmin />)

    expect(await screen.findByText('1 failed of 4,320 probes')).toBeInTheDocument()
    // 99.9967% is not a perfect record, so it is never rounded up to 100: tile and row agree.
    expect(screen.getAllByText('99.99%')).toHaveLength(2)
    expect(screen.getByText('of 21 summarised · 84 arrived')).toBeInTheDocument()
    expect(screen.getByText('184ms')).toBeInTheDocument()
    expect(screen.getByText('1 endpoint slower today')).toBeInTheDocument()
    expect(screen.getByText('1 · 6')).toBeInTheDocument()
    expect(screen.getByText('across 2 projects')).toBeInTheDocument()
  })

  it('draws a row per hostname and explains a day on hover', async () => {
    render(<DashboardAdmin />)

    expect(await screen.findByRole('img', { name: /www: 99.99% uptime, 1 days with failures/ })).toBeInTheDocument()
    fireEvent.mouseMove(screen.getByTestId('cell-www-2026-11-25'), { clientX: 10, clientY: 10 })

    const tooltip = screen.getByRole('tooltip')
    expect(within(tooltip).getByText('Some failed probes')).toBeInTheDocument()
    expect(within(tooltip).getByText('HTTP 502')).toBeInTheDocument()
  })

  it('lists outage issues without the heartbeat prefix, with how long they lasted', async () => {
    render(<DashboardAdmin />)

    expect(await screen.findByText('logs: NOTHING received from the stack in 30m')).toBeInTheDocument()
    expect(screen.getByText('16h 3m')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Issue #306 on GitHub' }))
      .toHaveAttribute('href', 'https://github.com/simonjamesrowe/simonrowe-dev-monorepo/issues/306')
  })

  it('says when the probe is off rather than showing an empty strip as healthy', async () => {
    mockUptime.mockResolvedValue(uptime({ probing: false, probingSince: null }))

    render(<DashboardAdmin />)

    expect(await screen.findByText(/uptime probe is off on this server/)).toBeInTheDocument()
  })

  it('refetches uptime for the chosen window', async () => {
    render(<DashboardAdmin />)
    await screen.findByText('1 failed of 4,320 probes')
    expect(mockUptime).toHaveBeenLastCalledWith(getAccessToken, 30)

    fireEvent.click(screen.getByRole('button', { name: '90 days' }))

    await waitFor(() => expect(mockUptime).toHaveBeenLastCalledWith(getAccessToken, 90))
    expect(screen.getByRole('button', { name: '90 days' })).toHaveAttribute('aria-pressed', 'true')
    expect(mockVulnerabilities).toHaveBeenCalledTimes(1)
  })

  it('names the status Dependency-Track answered with when it cannot be read', async () => {
    mockVulnerabilities.mockResolvedValue(vulnerabilities({
      status: 'UNAVAILABLE',
      detail: 'Dependency-Track answered 401 for /api/v1/project',
      projects: [],
      trend: [],
    }))

    render(<DashboardAdmin />)

    expect(await screen.findByText(/answered 401 for \/api\/v1\/project/)).toBeInTheDocument()
  })

  it('keeps the other panels when one fails', async () => {
    mockContent.mockRejectedValue(new Error('Request failed.'))

    render(<DashboardAdmin />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Request failed.')
    expect(await screen.findByText('simonrowe-dev/frontend')).toBeInTheDocument()
    expect(screen.getByText('Public hostnames')).toBeInTheDocument()
  })

  it('shows a week\'s counts on hover over the bars', async () => {
    render(<DashboardAdmin />)

    fireEvent.mouseMove(await screen.findByTestId('week-2026-11-23'), { clientX: 10, clientY: 10 })

    const tooltip = screen.getByRole('tooltip')
    expect(within(tooltip).getByText('Week of 23 Nov')).toBeInTheDocument()
    expect(within(tooltip).getByText('84')).toBeInTheDocument()
    expect(within(tooltip).getByText('25%')).toBeInTheDocument()
  })

  it('shows listened beside arrived and summarised, and says when it was not yet recorded', async () => {
    render(<DashboardAdmin />)

    fireEvent.mouseMove(await screen.findByTestId('week-2026-11-23'), { clientX: 10, clientY: 10 })
    let tooltip = screen.getByRole('tooltip')
    expect(within(tooltip).getByText('Listened')).toBeInTheDocument()
    expect(within(tooltip).getByText('9')).toBeInTheDocument()
    expect(within(tooltip).getByText('Posts listened')).toBeInTheDocument()

    fireEvent.mouseMove(screen.getByTestId('week-2026-11-09'), { clientX: 10, clientY: 10 })
    tooltip = screen.getByRole('tooltip')
    expect(within(tooltip).getByText('Not recorded')).toBeInTheDocument()
    expect(screen.getByText(/Listening history starts/)).toBeInTheDocument()
  })

  it('lists model-backed routes apart from the rest, slowest first', async () => {
    render(<DashboardAdmin />)

    const tables = await screen.findAllByRole('table', { name: /endpoints/i })
    expect(tables).toHaveLength(2)
    const [ordinary, modelBacked] = tables
    expect(within(ordinary).queryByText('/api/news/{articleId}/summary')).not.toBeInTheDocument()
    expect(within(ordinary).getAllByRole('row').slice(1).map(row => row.textContent))
      .toEqual([expect.stringContaining('/api/search'), expect.stringContaining('/api/news')])
    expect(within(ordinary).getByText('▲ Slower +31%')).toBeInTheDocument()
    expect(within(ordinary).getByText('1.0%')).toBeInTheDocument()
    expect(within(modelBacked).getByText('/api/news/{articleId}/summary')).toBeInTheDocument()
    expect(within(modelBacked).getByText('31.5s')).toBeInTheDocument()
  })

  it('breaks the sparkline over a day with no requests rather than drawing it as zero', async () => {
    render(<DashboardAdmin />)

    const spark = await screen.findByRole('img', { name: /p95 by day for \/api\/search/ })
    expect(spark.getAttribute('aria-label')).toContain('300ms, —, 420ms')
    expect(spark.querySelector('path')?.getAttribute('d')?.match(/M/g)).toHaveLength(2)
  })

  it('says when request timing is off rather than showing an empty table as fast', async () => {
    mockLatency.mockResolvedValue(latency({
      recording: false, since: null, routes: [], overall: { requests: 0, errors: 0, p95: null },
    }))

    render(<DashboardAdmin />)

    expect(await screen.findByText(/Request timing is off on this server/)).toBeInTheDocument()
  })

  it('ranks the themes of what was listened to, with counts and sources as text', async () => {
    render(<DashboardAdmin />)

    expect(await screen.findByText('AI agents & coding tools')).toBeInTheDocument()
    expect(screen.getByText('Claude Blog, The Rundown AI')).toBeInTheDocument()
    expect(screen.getByText(/2 of 20 articles listened to have no theme yet/)).toBeInTheDocument()
    expect(mockThemes).toHaveBeenCalledWith(getAccessToken, 30)
  })

  it('switches to what was summarised', async () => {
    render(<DashboardAdmin />)

    fireEvent.click(await screen.findByRole('button', { name: 'Summarised' }))

    expect(screen.getByText('Models & releases')).toBeInTheDocument()
    expect(screen.queryByText('Java & Spring')).not.toBeInTheDocument()
    expect(screen.getByText('60 articles summarised, all tagged.')).toBeInTheDocument()
  })

  it('opens on summarised when nothing was listened to, and says when tagging is off', async () => {
    mockThemes.mockResolvedValue(themes({
      tagging: false,
      listened: { total: 0, untagged: 0, themes: [] },
      summarised: { total: 4, untagged: 4, themes: [] },
    }))

    render(<DashboardAdmin />)

    expect(await screen.findByRole('button', { name: 'Summarised' }))
      .toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByText(/Theme tagging is off on this server/)).toBeInTheDocument()
  })
})
