import { useState } from 'react'

import type { ThemeBreakdown, ThemeReport } from '../../../services/dashboardApi'

type Basis = 'listened' | 'summarised'

const BASIS_LABELS: Record<Basis, string> = { listened: 'Listened', summarised: 'Summarised' }
/** The same series colours as the articles chart, so "listened" reads the same everywhere. */
const BASIS_CLASSES: Record<Basis, string> = {
  listened: 'admin-dash__theme-bar--listened',
  summarised: 'admin-dash__theme-bar--summarised',
}

/**
 * What the articles were about, as ranked bars. Every count is shown as text beside its bar,
 * so the colour carries nothing a reader needs.
 */
export function ThemesPanel({ report }: { report: ThemeReport }) {
  const [basis, setBasis] = useState<Basis>(report.listened.total > 0 ? 'listened' : 'summarised')
  const breakdown = report[basis]

  return (
    <section className="admin-dash__card" aria-labelledby="dash-themes">
      <header className="admin-dash__card-head">
        <div>
          <h2 id="dash-themes">Themes, last {report.days} days</h2>
          <p className="admin-dash__sub">
            One or two themes per article, picked from a fixed list. An article can count under
            more than one.
          </p>
        </div>
        <div className="admin-dash__range" role="group" aria-label="Which articles">
          {(Object.keys(BASIS_LABELS) as Basis[]).map(option => (
            <button
              aria-pressed={basis === option}
              key={option}
              onClick={() => setBasis(option)}
              type="button"
            >
              {BASIS_LABELS[option]}
            </button>
          ))}
        </div>
      </header>

      <ThemeBars basis={basis} breakdown={breakdown} />
      <ThemeNote basis={basis} breakdown={breakdown} report={report} />
    </section>
  )
}

function ThemeBars({ basis, breakdown }: { basis: Basis; breakdown: ThemeBreakdown }) {
  if (breakdown.themes.length === 0) return null
  const max = Math.max(...breakdown.themes.map(theme => theme.articles))
  return (
    <ul className="admin-dash__themes">
      {breakdown.themes.map(theme => (
        <li className="admin-dash__theme" key={theme.key}>
          <span className="admin-dash__theme-label">{theme.label}</span>
          <span className="admin-dash__theme-track" aria-hidden="true">
            <span
              className={`admin-dash__theme-bar ${theme.key === 'other'
                ? 'admin-dash__theme-bar--other' : BASIS_CLASSES[basis]}`}
              style={{ width: `${(theme.articles / max) * 100}%` }}
            />
          </span>
          <span className="admin-dash__num admin-dash__theme-count">
            {theme.articles}
            <span className="admin-dash__muted"> · {Math.round((theme.articles / breakdown.total) * 100)}%</span>
          </span>
          {theme.topSources.length > 0 && (
            <span className="admin-dash__theme-sources">{theme.topSources.join(', ')}</span>
          )}
        </li>
      ))}
    </ul>
  )
}

function ThemeNote({ basis, breakdown, report }: {
  basis: Basis
  breakdown: ThemeBreakdown
  report: ThemeReport
}) {
  const noun = basis === 'listened' ? 'listened to' : 'summarised'
  if (breakdown.total === 0) {
    return <p className="admin-dash__note">No articles {noun} in this window.</p>
  }
  if (breakdown.untagged === 0) {
    return <p className="admin-dash__note">{breakdown.total} articles {noun}, all tagged.</p>
  }
  return (
    <p className="admin-dash__note">
      {breakdown.untagged} of {breakdown.total} articles {noun} have no theme yet.{' '}
      {report.tagging
        ? 'They are tagged 20 at a time every ten minutes.'
        : 'Theme tagging is off on this server (DASHBOARD_THEMES_ENABLED).'}
    </p>
  )
}
