import {
  BookOpenText,
  CheckCheck,
  ChevronDown,
  ExternalLink,
  Headphones,
  Heart,
  Pause,
  Play,
  RotateCcw,
  RotateCw,
  SkipBack,
  SkipForward,
  TrainFront,
} from 'lucide-react'
import { useEffect, useRef, useState, type Ref } from 'react'
import { Link } from 'react-router-dom'

import { formatClock, formatDate, toTrack } from './playlistFormat'
import { ReadAlong } from './ReadAlong'
import { useReadAlongPreference } from './readAlongPreference'
import { useAdminRole } from '../../auth/useAdminRole'
import { useAuth } from '../../auth/useAuth'
import { itemKey, upNextOf, usePlaylistSnapshot } from '../../hooks/playlistStore'
import { usePlaylistActions } from '../../hooks/usePlaylistActions'
import { fetchArticleSummary } from '../../services/articleSummaryApi'
import { fetchBlogById } from '../../services/blogApi'
import { narrationMediaUrl } from '../narration/narrationMedia'
import { PLAYBACK_SPEEDS } from '../narration/playbackSpeeds'
import { useNarrationAudio } from '../narration/useNarrationAudio'
import { SnippetLayer } from '../snippets/SnippetLayer'
import { trackSource } from '../snippets/snippetSource'

const SKIP_BACK_SECONDS = 15
const SKIP_FORWARD_SECONDS = 30

/** Where the playlist page shows this card beside the list; narrower, the card is not shown. */
const WIDE_SCREEN = '(min-width: 901px)'

interface NowPlayingPanelProps {
  /** A card beside the playlist on wide screens, or the whole screen on a phone. */
  variant: 'card' | 'sheet'
  onClose?: () => void
  headingRef?: Ref<HTMLHeadingElement>
}

/**
 * What is playing, with the full set of controls. The playlist page shows it beside the list on
 * a wide screen; on a phone the docked bar opens it as a full-screen sheet from any page.
 */
export function NowPlayingPanel({ variant, onClose, headingRef }: NowPlayingPanelProps) {
  const {
    track, playing, position, duration, rate, upNext, journeyEndsAt,
    togglePlay, seek, setRate, next, previous, skipBy, setJourney, playQueue, markListened,
  } = useNarrationAudio()
  const { isAuthenticated } = useAuth()
  const isAdmin = useAdminRole()
  const readRef = useRef<HTMLDivElement>(null)
  const { data } = usePlaylistSnapshot()
  const { toggleFavourite } = usePlaylistActions()
  // Kept with the item it belongs to, so the render where the track has just changed never
  // pairs the new item with the old text (a snippet would be checked against the wrong one).
  const [loadedText, setLoadedText] = useState<{ key: string; body: string } | null>(null)
  const [reading, setReading] = useReadAlongPreference()

  const entry = track
    ? data?.items.find((item) => itemKey(item) === itemKey(track))
    : undefined
  const queue = data ? upNextOf(data.items) : []
  const queueIndex = track ? queue.findIndex((item) => itemKey(item) === itemKey(track)) : -1

  // Read along: fetch the text being heard, a summary or a post. Both are public, and cheap.
  const contentType = track?.contentType
  const contentId = track?.contentId
  const textKey = `${contentType}:${contentId}`
  const text = loadedText?.key === textKey ? loadedText.body : null
  useEffect(() => {
    if (!contentType || !contentId) return undefined
    const controller = new AbortController()
    const load = contentType === 'BLOG'
      ? fetchBlogById(contentId).then((blog) => blog.content)
      : fetchArticleSummary(contentId, { signal: controller.signal })
        .then((response) => (response.state === 'READY' ? response.body : null))
    load
      .then((body) => {
        if (!controller.signal.aborted && body) setLoadedText({ key: `${contentType}:${contentId}`, body })
      })
      .catch(() => {
        // The read-along is a nicety. The audio plays without it.
      })
    return () => controller.abort()
  }, [contentId, contentType])

  const toggleReading = () => setReading(!reading)

  // On the playlist page, reading takes the whole width and the list steps aside (see the CSS
  // keyed on `now-playing--reading`). Escape brings the list back, as it closes the phone sheet.
  // Only on a wide screen: narrower, this card is not shown at all, and the same key closes the
  // sheet instead, which must not also change the choice the sheet reads. A snippet's popover
  // stops its own Escape before it gets here.
  const readingPage = variant === 'card' && reading && !!text
  useEffect(() => {
    if (!readingPage) return undefined
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape' || event.defaultPrevented) return
      if (!window.matchMedia?.(WIDE_SCREEN).matches) return
      setReading(false)
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [readingPage, setReading])

  if (!track) {
    return (
      <div className={`now-playing now-playing--${variant} now-playing--idle`}>
        <Headphones aria-hidden="true" className="now-playing__idle-icon" size={28} />
        <p className="now-playing__idle-text">Nothing playing.</p>
        {queue.length > 0 && (
          <button
            className="now-playing__start"
            onClick={() => playQueue(queue.map(toTrack), 0)}
            type="button"
          >
            <Play aria-hidden="true" size={16} /> Play the playlist
          </button>
        )}
      </div>
    )
  }

  const total = duration || track.durationSeconds || 0
  const nextRate = PLAYBACK_SPEEDS[(PLAYBACK_SPEEDS.indexOf(rate) + 1) % PLAYBACK_SPEEDS.length]
  const minutesToStop = journeyEndsAt === null
    ? null
    : Math.max(0, Math.round((journeyEndsAt - Date.now()) / 60_000))

  return (
    <div className={`now-playing now-playing--${variant}${readingPage ? ' now-playing--reading' : ''}`}>
      {variant === 'sheet' && (
        <div className="now-playing__sheet-bar">
          <button
            aria-label="Close the player"
            className="now-playing__round"
            onClick={onClose}
            type="button"
          >
            <ChevronDown aria-hidden="true" size={20} />
          </button>
          <span className="now-playing__sheet-label">
            {track.fromPlaylist ? 'Playing from Playlist' : 'Now playing'}
          </span>
          <span aria-hidden="true" className="now-playing__sheet-spacer" />
        </div>
      )}

      {variant === 'sheet' && reading && text
        ? <ReadAlong className="read-along--sheet" markdown={text} timingsUrl={track.timingsUrl} />
        : (
          <div className="now-playing__art">
            {track.imageUrl
              ? <img alt="" src={narrationMediaUrl(track.imageUrl)} />
              : <Headphones aria-hidden="true" size={40} />}
          </div>
        )}

      <div className="now-playing__body">
        <p className="now-playing__from">
          <Headphones aria-hidden="true" size={14} />
          Now playing{queueIndex >= 0 ? ` · ${queueIndex + 1} of ${queue.length}` : ''}
        </p>
        <h2 className="now-playing__title" ref={headingRef} tabIndex={-1}>{track.title}</h2>
        <p className="now-playing__meta">
          {[
            track.contentType === 'BLOG' ? 'Blog post' : 'Summary',
            track.sourceName,
            formatDate(entry?.publishedAt),
          ].filter(Boolean).join(' · ')}
        </p>

        <input
          aria-label="Seek"
          className="now-playing__seek"
          max={Math.max(total, 1)}
          min={0}
          onChange={(event) => seek(Number(event.target.value))}
          step={1}
          style={{ '--fill': `${total > 0 ? (position / total) * 100 : 0}%` } as React.CSSProperties}
          type="range"
          value={Math.min(position, total || position)}
        />
        <div className="now-playing__times">
          <span>{formatClock(position)}</span>
          <span>−{formatClock(Math.max(0, total - position))}</span>
        </div>

        <div className="now-playing__controls">
          <button aria-label="Previous" className="now-playing__control" onClick={previous} type="button">
            <SkipBack aria-hidden="true" fill="currentColor" size={22} />
          </button>
          <button
            aria-label={`Back ${SKIP_BACK_SECONDS} seconds`}
            className="now-playing__control"
            onClick={() => skipBy(-SKIP_BACK_SECONDS)}
            type="button"
          >
            <RotateCcw aria-hidden="true" size={22} />
            <span aria-hidden="true" className="now-playing__skip-label">{SKIP_BACK_SECONDS}</span>
          </button>
          <button
            aria-label={playing ? 'Pause' : 'Play'}
            className="now-playing__control now-playing__control--main"
            onClick={togglePlay}
            type="button"
          >
            {playing
              ? <Pause aria-hidden="true" fill="currentColor" size={26} />
              : <Play aria-hidden="true" fill="currentColor" size={26} />}
          </button>
          <button
            aria-label={`Forward ${SKIP_FORWARD_SECONDS} seconds`}
            className="now-playing__control"
            onClick={() => skipBy(SKIP_FORWARD_SECONDS)}
            type="button"
          >
            <RotateCw aria-hidden="true" size={22} />
            <span aria-hidden="true" className="now-playing__skip-label">{SKIP_FORWARD_SECONDS}</span>
          </button>
          <button
            aria-label="Next"
            className="now-playing__control"
            disabled={upNext.length === 0}
            onClick={next}
            type="button"
          >
            <SkipForward aria-hidden="true" fill="currentColor" size={22} />
          </button>
        </div>

        <div className="now-playing__options">
          <button
            aria-label={`Playback speed ${rate}×. Change to ${nextRate}×`}
            className="now-playing__option"
            onClick={() => setRate(nextRate)}
            type="button"
          >
            {rate}×
          </button>
          {track.fromPlaylist && isAuthenticated && (
            <button
              aria-label={upNext.length > 0
                ? 'Mark as listened and play the next one'
                : 'Mark as listened'}
              className="now-playing__option"
              onClick={markListened}
              type="button"
            >
              <CheckCheck aria-hidden="true" size={14} /> Mark as listened
            </button>
          )}
          {text && (
            <button
              aria-pressed={reading}
              className={`now-playing__option${reading ? ' now-playing__option--on' : ''}`}
              onClick={toggleReading}
              type="button"
            >
              <BookOpenText aria-hidden="true" size={14} /> Read along
            </button>
          )}
          {minutesToStop !== null && (
            <button
              aria-label={`Pauses in ${minutesToStop} minutes. Cancel`}
              className="now-playing__option now-playing__option--on"
              onClick={() => setJourney(null)}
              type="button"
            >
              <TrainFront aria-hidden="true" size={14} /> Pauses in {minutesToStop} min
            </button>
          )}
          {entry?.favourite !== undefined && (isAuthenticated || entry.favourite) && (
            <button
              aria-pressed={entry.favourite}
              className={`now-playing__option${entry.favourite ? ' now-playing__option--hearted' : ''}`}
              disabled={!isAuthenticated}
              onClick={() => { void toggleFavourite(entry) }}
              type="button"
            >
              <Heart aria-hidden="true" fill={entry.favourite ? 'currentColor' : 'none'} size={14} />
              {entry.favourite ? 'Favourite' : 'Add to favourites'}
            </button>
          )}
        </div>

        {variant === 'sheet' && upNext.length > 0 && (
          <div className="now-playing__next">
            <div className="now-playing__next-head">
              <h3>Up next</h3>
              <Link onClick={onClose} to="/playlist">See all</Link>
            </div>
            <ul>
              {upNext.slice(0, 3).map((item) => (
                <li className="now-playing__next-item" key={itemKey(item)}>
                  {item.imageUrl
                    ? <img alt="" src={narrationMediaUrl(item.imageUrl)} />
                    : <span aria-hidden="true" className="now-playing__next-blank" />}
                  <span className="now-playing__next-title">{item.title}</span>
                  <span className="now-playing__next-time">{formatClock(item.durationSeconds ?? 0)}</span>
                </li>
              ))}
            </ul>
          </div>
        )}
      </div>

      {/* Outside the body, so the card can lay the text out below the controls or, while
          reading, beside them. */}
      {variant === 'card' && (
        <div className="now-playing__read">
          {text && (
            <>
              <h3 className="now-playing__read-title">
                {track.timingsUrl
                  ? 'Read along'
                  : track.contentType === 'BLOG' ? 'The post' : 'The summary'}
              </h3>
              <ReadAlong markdown={text} textRef={readRef} timingsUrl={track.timingsUrl} />
              {/* Snippets are kept from the text being heard, as from the summary drawer or
                  the post. Only on the wide card: the phone sheet has no room for the list. */}
              {isAdmin && (
                <SnippetLayer
                  body={text}
                  isFavourite={entry?.favourite ?? true}
                  onFavourite={() => {
                    if (entry && entry.favourite === false) void toggleFavourite(entry)
                  }}
                  proseRef={readRef}
                  source={trackSource(track, entry?.publishedAt ?? null)}
                />
              )}
            </>
          )}
          {track.external
            ? (
              <a className="now-playing__link" href={track.href} rel="noopener noreferrer" target="_blank">
                Open the original article <ExternalLink aria-hidden="true" size={14} />
              </a>
            )
            : <Link className="now-playing__link" to={track.href}>Read the post</Link>}
        </div>
      )}
    </div>
  )
}
