import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'

import { ALBUM, usePlay } from './play'
import type { AlbumSticker } from './types'
import { Loading, Need, Problem, Sticker } from './ui'

const PER_PAGE = 32

function Slot({ sticker: { number, text, tricky, state } }: { sticker: AlbumSticker }) {
  return text && state !== 'NEED'
    ? <Sticker word={text} tricky={tricky} state={state} number={number} />
    : <Need number={number} label={text ? 'Nearly' : 'Need'} />
}

export function Album() {
  const api = usePlay()
  const album = useQuery({ queryKey: ALBUM, queryFn: api.album, refetchOnMount: 'always' })
  const [page, setPage] = useState(0)
  if (album.error && !album.data) return <Problem error={album.error} onRetry={() => void album.refetch()} />
  if (!album.data) return <Loading />

  const { band, list, extras } = album.data
  const won = (stickers: AlbumSticker[]) => stickers.filter((sticker) => sticker.state !== 'NEED')
  const got = won(list).length
  const shiny = [...list, ...extras].filter((sticker) => sticker.state === 'SHINY').length
  const pages = Math.ceil(list.length / PER_PAGE)
  const onExtras = page === pages
  const shown = onExtras ? extras : list.slice(page * PER_PAGE, (page + 1) * PER_PAGE)
  return (
    <>
      <h1 className="bw-h1">{got} got. {list.length - got} to go.</h1>
      <p className="bw-lead">
        The Year {band.replace('-', ' and ')} word list. {shiny} of your stickers {shiny === 1 ? 'is' : 'are'} shiny.
        A sticker turns shiny when you spell it right again two weeks later.
      </p>
      <div className="bw-tabs">
        {Array.from({ length: pages }, (_, index) => (
          <button key={index} type="button" aria-pressed={page === index} onClick={() => setPage(index)}>
            {index * PER_PAGE + 1} to {Math.min(list.length, (index + 1) * PER_PAGE)}
          </button>
        ))}
        <button type="button" aria-pressed={onExtras} onClick={() => setPage(pages)}>Extra words ({won(extras).length})</button>
      </div>
      {onExtras && (
        <p className="bw-lead">{extras.length ? 'This page never fills up. School words and extra words go here.' : 'Nothing here yet. Play new words to start it.'}</p>
      )}
      <div className="bw-album">{shown.map((sticker) => <Slot key={sticker.number} sticker={sticker} />)}</div>
    </>
  )
}
