import type { CSSProperties, ReactNode } from 'react'
import { useQueryClient } from '@tanstack/react-query'

import { HOME } from './play'
import type { Home } from './types'
import { Mascot } from './ui'

/** Stars that fly out from behind the child's animal, or from behind whatever is given instead. */
export function Cheer({ stars = 16, children }: { stars?: number; children?: ReactNode }) {
  // Only looked up, not asked for again: that would fetch the points while they are being added to.
  const home = useQueryClient().getQueryData<Home>(HOME)
  return (
    <div className="bw-cheer">
      <span aria-hidden="true">
        {Array.from({ length: stars }, (_, index) => (
          <i key={index} style={{
            '--turn': `${(360 / stars) * index + (index % 3) * 7}deg`,
            '--far': `${88 + (index * 37) % 62}px`,
            '--late': `${(index % 4) * 0.035}s`,
          } as CSSProperties} />
        ))}
      </span>
      {children ?? <div className="bw-cheer__hop"><Mascot name={home?.mascot ?? 'fox'} /></div>}
    </div>
  )
}
