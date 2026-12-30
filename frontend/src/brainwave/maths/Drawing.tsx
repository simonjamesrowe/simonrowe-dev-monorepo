import type { ReactNode } from 'react'

import type { Picture, PictureKind } from '../types'

type Point = [number, number]
type Draw = (numbers: number[], labels: string[]) => { width: number; height: number; art: ReactNode }

const FILL = '#ffcdbb'
const SLICES = ['#ffcdbb', '#c7dcff', '#ffe796', '#c4ead9']
const path = (...points: Point[]) => points.map((point) => point.join(',')).join(' ')
/** A point some way from another, with 0 to the right and 90 straight up. */
const towards = ([x, y]: Point, degrees: number, far: number): Point =>
  [x + far * Math.cos(degrees * Math.PI / 180), y - far * Math.sin(degrees * Math.PI / 180)]

function Label({ at: [x, y], children, side = 'middle' }: { at: Point; children: ReactNode; side?: 'start' | 'middle' | 'end' }) {
  return <text x={x} y={y} textAnchor={side} dominantBaseline="central">{children}</text>
}
function Line({ from, to, dashed = false }: { from: Point; to: Point; dashed?: boolean }) {
  return <line x1={from[0]} y1={from[1]} x2={to[0]} y2={to[1]} strokeDasharray={dashed ? '6 5' : undefined} />
}
/** The curve that marks an angle, going clockwise from one direction to the other. */
function Arc({ at, from, to, far = 24 }: { at: Point; from: number; to: number; far?: number }) {
  const start = towards(at, from, far)
  const end = towards(at, to, far)
  return <path d={`M${start} A${far} ${far} 0 ${from - to > 180 ? 1 : 0} 1 ${end}`} fill="none" strokeWidth="2" />
}
/** A label inside an angle, further from the corner the narrower the angle is. */
const inside = (at: Point, direction: number, size: number): Point =>
  towards(at, direction, Math.max(50, 20 / Math.sin(Math.min(size, 180) / 2 * Math.PI / 180)))

/** The two lengths as big as fits, but never so thin that there is nothing to see. */
function fit(wide: number, high: number, mostWide = 240, mostHigh = 150): Point {
  const scale = Math.min(mostWide / wide, mostHigh / high)
  return [Math.max(60, wide * scale), Math.max(50, high * scale)]
}

/** Angles side by side round one point, clockwise from a direction. */
function around(sizes: number[], labels: string[], start: number, centre: Point, far: number) {
  return sizes.map((size, index) => {
    const from = start - sizes.slice(0, index).reduce((total, before) => total + before, 0)
    return (
      <g key={index}>
        <Line from={centre} to={towards(centre, from, far)} />
        <Line from={centre} to={towards(centre, from - size, far)} />
        {labels[index] && <Arc at={centre} from={from} to={from - size} />}
        {labels[index] && <Label at={inside(centre, from - size / 2, size)}>{labels[index]}</Label>}
      </g>
    )
  })
}

/** A shape with its height dashed inside, for areas that need the height and not the slope. */
function sloped(corners: Point[], top: Point, base: number, [wide, high]: string[], width: number) {
  const foot: Point = [top[0], base]
  return (
    <>
      <polygon points={path(...corners)} fill={FILL} />
      <Line from={top} to={foot} dashed />
      <polyline points={path([foot[0] + 11, base], [foot[0] + 11, base - 11], [foot[0], base - 11])} fill="none" strokeWidth="1.5" />
      <Label at={[foot[0] + 8, (top[1] + base) / 2]} side="start">{high}</Label>
      <Label at={[width / 2, base + 20]}>{wide}</Label>
    </>
  )
}

const DRAWN: Record<PictureKind, Draw> = {
  BAR: ([shaded, parts]) => {
    const each = 400 / parts
    return {
      width: 404, height: 74,
      art: Array.from({ length: parts }, (_, index) => <rect key={index} x={2 + index * each} y="2" width={each} height="70" fill={index < shaded ? '#ff9a78' : '#fff'} />),
    }
  },
  CLOCK: ([hour, minute]) => {
    const centre: Point = [110, 110]
    return {
      width: 220, height: 220,
      art: (
        <>
          <circle cx="110" cy="110" r="106" fill="#fff" />
          {Array.from({ length: 60 }, (_, tick) => tick % 5 !== 0 && <circle key={tick} cx={towards(centre, tick * 6, 99)[0]} cy={towards(centre, tick * 6, 99)[1]} r="1" />)}
          {Array.from({ length: 12 }, (_, index) => <Label key={index} at={towards(centre, 60 - index * 30, 86)}>{index + 1}</Label>)}
          <g strokeLinecap="round">
            <g strokeWidth="8"><Line from={centre} to={towards(centre, 90 - hour % 12 * 30 - minute / 2, 46)} /></g>
            <g strokeWidth="4.5"><Line from={centre} to={towards(centre, 90 - minute * 6, 74)} /></g>
          </g>
          <circle cx="110" cy="110" r="6" fill="currentColor" />
        </>
      ),
    }
  },
  RECTANGLE: ([w, h], [wide, high]) => {
    const [width, height] = fit(w, h)
    return {
      width: width + 74, height: height + 36,
      art: (
        <>
          <rect x="2" y="2" width={width} height={height} fill={FILL} />
          <Label at={[2 + width / 2, height + 20]}>{wide}</Label>
          <Label at={[width + 12, 2 + height / 2]} side="start">{high}</Label>
        </>
      ),
    }
  },
  TRIANGLE: ([w, h], labels) => {
    const [width, height] = fit(w, h)
    const top: Point = [2 + width * 0.35, 3]
    const base = height + 3
    return { width: width + 4, height: height + 38, art: sloped([[2, base], top, [2 + width, base]], top, base, labels, width) }
  },
  PARALLELOGRAM: ([w, h], labels) => {
    const [width, height] = fit(w, h, 220)
    const lean = Math.min(46, width * 0.3)
    const top: Point = [2 + lean, 3]
    const base = height + 3
    return {
      width: width + lean + 4, height: height + 38,
      art: sloped([[2, base], top, [2 + lean + width, 3], [2 + width, base]], top, base, labels, width),
    }
  },
  CUBOID: ([l, w, h], [long, wide, high]) => {
    const back = w * 0.5
    const scale = Math.min(230 / (l + back), 150 / (h + back))
    const [width, height, lean] = [l * scale, h * scale, back * scale]
    const left = 54
    const [top, base] = [lean + 3, lean + height + 3]
    return {
      width: left + width + lean + 60, height: base + 36,
      art: (
        <>
          <polygon points={path([left, top], [left + lean, 3], [left + lean + width, 3], [left + width, top])} fill="#ffe4da" />
          <polygon points={path([left + width, top], [left + width + lean, 3], [left + width + lean, 3 + height], [left + width, base])} fill="#ffb59c" />
          <rect x={left} y={top} width={width} height={height} fill={FILL} />
          <Label at={[left + width / 2, base + 20]}>{long}</Label>
          <Label at={[left - 8, (top + base) / 2]} side="end">{high}</Label>
          <Label at={[left + width + lean / 2 + 10, base - lean / 2 + 12]} side="start">{wide}</Label>
        </>
      ),
    }
  },
  ANGLE: ([degrees]) => {
    const corner: Point = [150, 160]
    return {
      width: 300, height: 176,
      art: (
        <g strokeWidth="4" strokeLinecap="round" strokeLinejoin="round">
          <polyline points={path(towards(corner, 0, 140), corner, towards(corner, degrees, 145))} fill="none" />
          <Arc at={corner} from={degrees} to={0} far={34} />
        </g>
      ),
    }
  },
  LINE_ANGLES: (sizes, labels) => ({ width: 320, height: 168, art: around(sizes, labels, 180, [160, 156], 150) }),
  POINT_ANGLES: (sizes, labels) => ({ width: 260, height: 260, art: around(sizes, labels, 90, [130, 130], 122) }),
  CROSSED_ANGLES: (sizes, labels) => ({ width: 300, height: 220, art: around(sizes, labels, 180 + sizes[0] / 2, [150, 110], 130) }),
  TRIANGLE_ANGLES: ([left, right, top], labels) => {
    const slope = (degrees: number) => Math.tan(degrees * Math.PI / 180)
    const along = slope(right) / (slope(left) + slope(right))
    const [width, height] = fit(1, along * slope(left), 300, 210)
    const base = height + 8
    const [a, b, c]: Point[] = [[4, base], [4 + width, base], [4 + width * along, 4]]
    return {
      width: width + 8, height: height + 12,
      art: (
        <>
          <polygon points={path(a, c, b)} fill="#fff" />
          <Arc at={a} from={left} to={0} />
          <Arc at={b} from={180} to={180 - right} />
          <Arc at={c} from={360 - right} to={180 + left} />
          <Label at={inside(a, left / 2, left)}>{labels[0]}</Label>
          <Label at={inside(b, 180 - right / 2, right)}>{labels[1]}</Label>
          <Label at={inside(c, 180 + left + top / 2, top)}>{labels[2]}</Label>
        </>
      ),
    }
  },
  CHART: ([gap, ...values], names) => {
    const lines = Math.max(...values) / gap + 1
    const base = 14 + lines * 28
    return {
      width: 400, height: base + 34,
      art: (
        <>
          {Array.from({ length: lines + 1 }, (_, line) => (
            <g key={line}>
              <g stroke="#b3c7de" strokeWidth="1.5"><Line from={[46, base - line * 28]} to={[396, base - line * 28]} /></g>
              <Label at={[38, base - line * 28]} side="end">{line * gap}</Label>
            </g>
          ))}
          {values.map((value, index) => {
            const x = 62 + index * 84
            return (
              <g key={index}>
                <rect x={x} y={base - value / gap * 28} width="56" height={value / gap * 28} fill="#ff9a78" />
                <Label at={[x + 28, base + 19]}>{names[index]}</Label>
              </g>
            )
          })}
          <Line from={[46, 10]} to={[46, base]} />
          <Line from={[46, base]} to={[396, base]} />
        </>
      ),
    }
  },
  PIE: (sizes, names) => {
    const centre: Point = [180, 130]
    return {
      width: 360, height: 260,
      art: sizes.map((size, index) => {
        const from = 90 - sizes.slice(0, index).reduce((total, before) => total + before, 0)
        const half = from - size / 2
        const label = towards(centre, half, 112)
        const across = Math.cos(half * Math.PI / 180)
        const side = Math.abs(across) < 0.2 ? 'middle' : across > 0 ? 'start' : 'end'
        return (
          <g key={index}>
            <path d={`M${centre} L${towards(centre, from, 92)} A92 92 0 ${size > 180 ? 1 : 0} 1 ${towards(centre, from - size, 92)} Z`} fill={SLICES[index]} strokeLinejoin="round" />
            <Label at={[label[0], label[1] - 9]} side={side}>{names[index]}</Label>
            <Label at={[label[0], label[1] + 11]} side={side}>{size}°</Label>
          </g>
        )
      }),
    }
  },
  GRID: ([across, up]) => {
    const square = 24
    const at = (x: number, y: number): Point => [172 + x * square, 172 - y * square]
    const steps = Array.from({ length: 13 }, (_, index) => index - 6)
    return {
      width: 344, height: 344,
      art: (
        <>
          <g stroke="#c6d7ea" strokeWidth="1.5">
            {steps.map((step) => <g key={step}><Line from={at(step, -6)} to={at(step, 6)} /><Line from={at(-6, step)} to={at(6, step)} /></g>)}
          </g>
          <Line from={at(-6.4, 0)} to={at(6.4, 0)} />
          <Line from={at(0, -6.4)} to={at(0, 6.4)} />
          <g className="bw-drawing__small">
            {steps.filter(Boolean).map((step) => (
              <g key={step}><Label at={at(step, -0.42)}>{`${step}`.replace('-', '−')}</Label><Label at={at(-0.45, step)}>{`${step}`.replace('-', '−')}</Label></g>
            ))}
          </g>
          <Label at={at(6.75, 0)}>x</Label>
          <Label at={at(0, 6.8)}>y</Label>
          <circle cx={at(across, up)[0]} cy={at(across, up)[1]} r="7" fill="#d1431b" stroke="#fff" />
        </>
      ),
    }
  },
}

/** A question's picture, drawn from its numbers and read out from its description. */
export function Drawing({ picture: { kind, numbers, labels, description } }: { picture: Picture }) {
  const { width, height, art } = DRAWN[kind](numbers, labels)
  return (
    <svg viewBox={`0 0 ${width} ${height}`} role="img" aria-label={description} className="bw-drawing" style={{ width: `${width * 1.15}px` }}>
      {art}
    </svg>
  )
}

