import { useState } from 'react'

import type { LatencyReport, RouteLatency } from '../../../services/dashboardApi'
import { TooltipRow } from './ChartTooltip'
import { useChartTooltip } from './useChartTooltip'
import { dateTime, millis, shortDate } from './format'

const SHOWN = 12
const SPARK_WIDTH = 84
const SPARK_HEIGHT = 22

/**
 * Endpoints by p95, slowest first. Model-backed routes are listed apart: a summary that takes
 * 30 seconds is working, and ranking it with the rest would hide the regressions that matter.
 */
export function LatencyPanel({ report }: { report: LatencyReport }) {
  const [showAll, setShowAll] = useState(false)
  const { show, hide, tooltip } = useChartTooltip()
  const ordinary = report.routes.filter(route => !route.modelBacked)
  const modelBacked = report.routes.filter(route => route.modelBacked)
  const shown = showAll ? ordinary : ordinary.slice(0, SHOWN)

  return (
    <section className="admin-dash__card admin-dash__card--wide" aria-labelledby="dash-latency">
      <header className="admin-dash__card-head">
        <div>
          <h2 id="dash-latency">Endpoints by p95, last {report.days.length} days</h2>
          <p className="admin-dash__sub">
            Route templates only, timed from the request reaching the backend (authentication
            included) to the response. Trend compares the last 24 hours with the days before.
          </p>
        </div>
        <span className="admin-dash__source">Request timings · latency_hours</span>
      </header>

      <LatencyNote report={report} />

      {ordinary.length > 0 && (
        <RouteTable
          caption="Endpoints"
          days={report.days}
          onLeave={hide}
          onSpark={show}
          routes={shown}
        />
      )}
      {ordinary.length > SHOWN && (
        <button className="admin-dash__more" onClick={() => setShowAll(all => !all)} type="button">
          {showAll ? 'Show the slowest 12' : `Show all ${ordinary.length}`}
        </button>
      )}

      {modelBacked.length > 0 && (
        <>
          <h3 className="admin-dash__subhead">Model-backed, slow by design</h3>
          <RouteTable
            caption="Model-backed endpoints"
            days={report.days}
            onLeave={hide}
            onSpark={show}
            routes={modelBacked}
          />
        </>
      )}
      {tooltip}
    </section>
  )
}

function LatencyNote({ report }: { report: LatencyReport }) {
  if (report.routes.length > 0) {
    return report.since
      ? <p className="admin-dash__note">Timings kept since {dateTime(report.since)}, for 30 days.</p>
      : null
  }
  return (
    <p className="admin-dash__note">
      {report.recording
        ? 'No requests timed yet. Timings are written every five minutes.'
        : 'Request timing is off on this server (DASHBOARD_LATENCY_ENABLED).'}
    </p>
  )
}

function RouteTable({ caption, routes, days, onSpark, onLeave }: {
  caption: string
  routes: RouteLatency[]
  days: string[]
  onSpark: ReturnType<typeof useChartTooltip>['show']
  onLeave: () => void
}) {
  return (
    <div className="admin-dash__table-wrap">
      <table className="admin-dash__table admin-dash__table--latency">
        <caption className="admin-dash__visually-hidden">{caption}</caption>
        {/* Fixed widths, so the ordinary and model-backed tables line up column for column. */}
        <colgroup>
          <col />
          <col className="admin-dash__col-num" />
          <col className="admin-dash__col-num" />
          <col className="admin-dash__col-num" />
          <col className="admin-dash__col-num" />
          <col className="admin-dash__col-num" />
          <col className="admin-dash__col-spark" />
          <col className="admin-dash__col-trend" />
        </colgroup>
        <thead>
          <tr>
            <th>Route</th>
            <th className="admin-dash__num">Req / day</th>
            <th className="admin-dash__num">p50</th>
            <th className="admin-dash__num">p95</th>
            <th className="admin-dash__num">p99</th>
            <th className="admin-dash__num">5xx</th>
            <th>p95 by day</th>
            <th>Last 24h</th>
          </tr>
        </thead>
        <tbody>
          {routes.map(route => (
            <tr key={`${route.method} ${route.uri}`}>
              <td>
                <span className="admin-dash__method">{route.method}</span>
                <span className="admin-dash__mono">{route.uri}</span>
              </td>
              <td className="admin-dash__num">{perDay(route.requests, days.length)}</td>
              <td className="admin-dash__num">{millis(route.p50)}</td>
              <td className="admin-dash__num"><strong>{millis(route.p95)}</strong></td>
              <td className="admin-dash__num">{millis(route.p99)}</td>
              <td className="admin-dash__num">
                {route.errors ? `${((route.errors / route.requests) * 100).toFixed(1)}%` : '—'}
              </td>
              <td onMouseLeave={onLeave}>
                <Sparkline route={route} onSpark={onSpark} />
              </td>
              <td><TrendPill route={route} /></td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function Sparkline({ route, onSpark }: {
  route: RouteLatency
  onSpark: ReturnType<typeof useChartTooltip>['show']
}) {
  const values = route.daily.map(day => day.p95)
  const present = values.filter((v): v is number => v !== null)
  if (present.length === 0) return <span className="admin-dash__muted">—</span>
  const max = Math.max(...present)
  const min = Math.min(...present)
  const span = max - min || 1
  const step = SPARK_WIDTH / Math.max(1, values.length - 1)
  const y = (v: number) => SPARK_HEIGHT - 3 - ((v - min) / span) * (SPARK_HEIGHT - 6)
  // A day with no requests breaks the line rather than being drawn as zero.
  let path = ''
  let drawing = false
  values.forEach((v, i) => {
    if (v === null) {
      drawing = false
      return
    }
    path += `${drawing ? 'L' : 'M'}${(i * step).toFixed(1)} ${y(v).toFixed(1)}`
    drawing = true
  })
  return (
    <svg
      className="admin-dash__spark"
      width={SPARK_WIDTH}
      height={SPARK_HEIGHT}
      role="img"
      aria-label={`p95 by day for ${route.uri}: ${values.map(v => millis(v)).join(', ')}`}
      onMouseMove={event => onSpark(event, (
        <>
          <div className="admin-dash__tooltip-title">{route.method} {route.uri}</div>
          {route.daily.map(day => (
            <TooltipRow
              key={day.date}
              label={shortDate(day.date)}
              value={day.p95 === null ? 'no requests' : `${millis(day.p95)} · ${day.requests}`}
            />
          ))}
        </>
      ))}
    >
      <path d={path} />
      {present.length === 1 && values.map((v, i) => v !== null && (
        <circle cx={i * step} cy={y(v)} key={i} r={2} />
      ))}
    </svg>
  )
}

function TrendPill({ route }: { route: RouteLatency }) {
  const { direction, changePercent } = route.trend
  if (direction === 'SLOWER') {
    return <span className="admin-dash__pill admin-dash__pill--warn">▲ Slower +{changePercent}%</span>
  }
  if (direction === 'FASTER') {
    return <span className="admin-dash__pill admin-dash__pill--ok">▼ Faster {Math.abs(changePercent ?? 0)}%</span>
  }
  if (direction === 'STEADY') {
    return <span className="admin-dash__muted">Steady</span>
  }
  return <span className="admin-dash__muted" title="Too few requests to compare">—</span>
}

function perDay(requests: number, days: number): string {
  const value = requests / Math.max(1, days)
  return value < 10 ? value.toFixed(1) : Math.round(value).toLocaleString('en-GB')
}
