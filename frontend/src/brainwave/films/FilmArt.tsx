import type { ReactNode } from 'react'

import type { On } from './films'

type Point = [number, number]

const INK = '#14284b'
const CORAL = '#ff9a78'
const BLUE = '#8fb6ff'
const SUN = '#ffdf73'
const GREEN = '#7fd3aa'
const RED = '#d1431b'

const mix = (from: number, to: number, amount: number) => from + (to - from) * amount
const between = ([ax, ay]: Point, [bx, by]: Point, amount: number): Point => [mix(ax, bx, amount), mix(ay, by, amount)]
const range = (count: number) => Array.from({ length: count }, (_, index) => index)
const path = (points: Point[]) => points.map((point) => point.join(',')).join(' ')
const towards = ([x, y]: Point, degrees: number, far: number): Point =>
  [x + far * Math.cos(degrees * Math.PI / 180), y - far * Math.sin(degrees * Math.PI / 180)]

function Text({ at: [x, y], size = 26, show = 1, colour = INK, children }: { at: Point; size?: number; show?: number; colour?: string; children: ReactNode }) {
  return <text x={x} y={y} fontSize={size} opacity={show} fill={colour} stroke="none" textAnchor="middle" dominantBaseline="central">{children}</text>
}
function Fraction({ at: [x, y], top, bottom, showTop = 1, showBottom = 1, line = Math.max(showTop, showBottom), size = 44, colour = INK }: {
  at: Point; top: ReactNode; bottom: ReactNode; showTop?: number; showBottom?: number; line?: number; size?: number; colour?: string
}) {
  return (
    <>
      <Text at={[x, y - size * 0.62]} size={size} show={showTop} colour={colour}>{top}</Text>
      <line x1={x - size * 0.5} x2={x + size * 0.5} y1={y} y2={y} opacity={line} strokeWidth="4" stroke={colour} />
      <Text at={[x, y + size * 0.72]} size={size} show={showBottom} colour={colour}>{bottom}</Text>
    </>
  )
}
/** A bar cut into parts, with the cuts drawn downwards as they are made. */
function Bar({ x, y, width, height = 80, cuts, cut = 1, children }: {
  x: number; y: number; width: number; height?: number; cuts: number[]; cut?: number; children?: ReactNode
}) {
  return (
    <>
      <rect x={x} y={y} width={width} height={height} fill="#fff" stroke="none" />
      {children}
      {cut > 0 && cuts.map((at) => <line key={at} x1={x + width * at} x2={x + width * at} y1={y} y2={y + height * cut} />)}
      <rect x={x} y={y} width={width} height={height} fill="none" />
    </>
  )
}
const evenly = (parts: number) => range(parts - 1).map((index) => (index + 1) / parts)
/** One of a row of things said one after another, such as counting. */
const nth = (on: On, scene: number, index: number, count: number, from: number, to: number) => {
  const each = (to - from) / count
  return on(scene, from + index * each, from + (index + 0.6) * each)
}

const whatItSays = (on: On) => {
  const [x, y, width] = [50, 40, 540]
  const uneven = on(4, 0.1, 0.35)
  const even = evenly(5)
  const wrong = [0.12, 0.2, 0.58, 0.72].map((at, index) => mix(even[index], at, uneven))
  const edges = [0, ...wrong, 1]
  return (
    <>
      <Bar x={x} y={y} width={width} height={96} cuts={wrong} cut={on(0, 0.3, 0.8)}>
        <rect x={x} y={y} width={width * edges[1] * on(2, 0.1, 0.25)} height="96" fill={CORAL} stroke="none" />
        <rect x={x + width * edges[1]} y={y} width={width * (edges[2] - edges[1]) * on(2, 0.25, 0.4)} height="96" fill={CORAL} stroke="none" />
      </Bar>
      {range(5).map((index) => <Text key={index} at={[x + width * (index + 0.5) / 5, 164]} show={nth(on, 1, index, 5, 0.26, 0.68) * (1 - uneven)}>{index + 1}</Text>)}
      <g opacity={1 - uneven}><Fraction at={[320, 282]} top="2" bottom="5" size={54} showTop={on(2, 0.55, 0.7)} showBottom={on(1, 0.74, 0.86)} /></g>
      <g opacity={uneven} stroke={RED} strokeWidth="10" strokeLinecap="round"><path d="M290 230 350 290M350 230 290 290" /></g>
    </>
  )
}

const sameAmount = (on: On) => {
  const [x, y, width] = [50, 50, 540]
  const lit = 1 + 0.06 * on(3, 0.45, 0.6)
  return (
    <>
      <Bar x={x} y={y} width={width} cuts={[0.5]}>
        <rect x={x} y={y} width={width / 2 * on(0, 0.3, 0.7)} height="80" fill={CORAL} stroke="none" />
      </Bar>
      <g opacity={on(1, 0, 0.2)}>
        <Bar x={x} y={y + 100} width={width} cuts={[0.5]}>
          <rect x={x} y={y + 100} width={width / 2} height="80" fill={CORAL} stroke="none" />
          {on(1) > 0 && [1, 2, 4, 5].map((part) => (
            <line key={part} x1={x + width * part / 6} x2={x + width * part / 6} y1={y + 100} y2={y + 100 + 80 * on(1, 0.35, 0.8)} stroke={RED} strokeWidth="4" />
          ))}
        </Bar>
      </g>
      {range(6).map((index) => <Text key={index} at={[x + width * (index + 0.5) / 6, y + 140]} show={nth(on, 2, index, 6, 0.02, 0.35)}>{index + 1}</Text>)}
      <g transform={`translate(320 300) scale(${lit}) translate(-320 -300)`}>
        <Fraction at={[200, 300]} top="1" bottom="2" size={40} showTop={on(0, 0.6, 0.8)} showBottom={on(0, 0.6, 0.8)} />
        <Text at={[320, 300]} size={40} show={on(3, 0.45, 0.6)}>=</Text>
        <Fraction at={[440, 300]} top="3" bottom="6" size={40} showTop={on(2, 0.4, 0.55)} showBottom={on(2, 0.2, 0.35)} />
      </g>
      <Text at={[320, 272]} size={24} colour={RED} show={on(4, 0.25, 0.4)}>× 3</Text>
      <Text at={[320, 330]} size={24} colour={RED} show={on(4, 0.02, 0.15)}>× 3</Text>
    </>
  )
}

const pastAndTo = (on: On) => {
  const centre: Point = [220, 180]
  // It is three o'clock, then twenty past, then twenty to four.
  const minutes = 20 * on(1, 0.32, 0.95) + 20 * on(3, 0, 0.2)
  const swept = on(3, 0.62, 0.98)
  const past = on(1, 0.32, 0.5) * (1 - on(3, 0, 0.12))
  const wedge = (from: number, to: number) => {
    const [start, end] = [towards(centre, 90 - from * 6, 146), towards(centre, 90 - to * 6, 146)]
    return `M${centre} L${start} A146 146 0 ${to - from > 30 ? 1 : 0} 1 ${end}Z`
  }
  const hour = -minutes / 2
  return (
    <>
      <circle cx={centre[0]} cy={centre[1]} r="150" fill="#fff" />
      {past > 0 && minutes > 0.1 && <path d={wedge(0, Math.min(minutes, 20))} fill={SUN} stroke="none" opacity={past} />}
      {swept > 0 && <path d={wedge(40, mix(40.1, 59.99, swept))} fill={GREEN} stroke="none" />}
      {range(12).map((index) => <Text key={index} at={towards(centre, 60 - index * 30, 124)} size={24}>{index + 1}</Text>)}
      <g strokeLinecap="round">
        <line x1={centre[0]} y1={centre[1]} x2={towards(centre, hour, 70)[0]} y2={towards(centre, hour, 70)[1]} strokeWidth={9 + 4 * (on(0, 0, 0.1) - on(0, 0.4, 0.5))} stroke={RED} />
        <line x1={centre[0]} y1={centre[1]} x2={towards(centre, 90 - minutes * 6, 104)[0]} y2={towards(centre, 90 - minutes * 6, 104)[1]} strokeWidth={5 + 4 * (on(0, 0.5, 0.6) - on(0, 0.95, 1))} />
      </g>
      <circle cx={centre[0]} cy={centre[1]} r="8" fill={INK} />
      {range(4).map((index) => (
        <g key={index}>
          <Text at={towards(centre, 60 - index * 30, 166)} size={20} colour={RED} show={nth(on, 1, index, 4, 0.55, 0.95) * (1 - on(3, 0, 0.12))}>{(index + 1) * 5}</Text>
          <Text at={towards(centre, 180 - index * 30, 166)} size={20} colour={RED} show={nth(on, 3, index, 4, 0.7, 0.98)}>{(index + 1) * 5}</Text>
        </g>
      ))}
      <Text at={[510, 160]} size={32} show={on(2, 0.5, 0.65) * (1 - on(3, 0, 0.12))}>20 past 3</Text>
      <Text at={[510, 160]} size={32} show={on(4, 0.5, 0.65)}>20 to 4</Text>
    </>
  )
}

const allTheWay = (on: On) => {
  const [left, top, right, bottom] = [130, 50, 450, 250]
  const corners: Point[] = [[left, top], [right, top], [right, bottom], [left, bottom], [left, top]]
  const walks = [on(1, 0.05, 0.4), on(1, 0.6, 0.9), on(2, 0.4, 0.68), on(2, 0.78, 0.98)]
  const side = walks.filter((walk) => walk > 0).length - 1
  const ant = side < 0 ? corners[0] : between(corners[side], corners[side + 1], walks[side])
  const [tops, sides] = ['8 cm', '5 cm']
  return (
    <>
      <rect x={left} y={top} width={right - left} height={bottom - top} fill="#fff" />
      <g stroke={CORAL} strokeWidth="9" strokeLinecap="round">
        {walks.map((walk, index) => walk > 0 && (
          <line key={index} x1={corners[index][0]} y1={corners[index][1]} x2={between(corners[index], corners[index + 1], walk)[0]} y2={between(corners[index], corners[index + 1], walk)[1]} />
        ))}
      </g>
      <Text at={[290, 24]}>{tops}</Text>
      <Text at={[492, 150]}>{sides}</Text>
      <Text at={[290, 278]} colour={RED} show={on(2, 0.5, 0.65)}>{tops}</Text>
      <Text at={[86, 150]} colour={RED} show={on(2, 0.85, 0.96)}>{sides}</Text>
      <g transform={`translate(${ant})`}>
        <g fill={INK} stroke={INK} strokeWidth="2.5" strokeLinecap="round">
          <circle cx="-10" cy="0" r="7" /><circle cx="0" cy="0" r="5" /><circle cx="9" cy="0" r="6" />
          <path d="M-3 0-9-12M0 0 1-13M3 0 11-12M-3 0-9 12M0 0 1 13M3 0 11 12" fill="none" />
        </g>
      </g>
      {[['8', 196], ['5', 244], ['8', 308], ['5', 372]].map(([length, x], index) => (
        <Text key={x} at={[Number(x), 326]} size={32} show={nth(on, 3, index, 4, 0.28, 0.66)}>{index ? `+ ${length}` : length}</Text>
      ))}
      <Text at={[474, 326]} size={32} colour={RED} show={on(3, 0.74, 0.86)}>= 26 cm</Text>
    </>
  )
}

const swapATen = (on: On) => {
  const swapped = on(2, 0.12, 0.4)
  const onesGone = on(3, 0.05, 0.4)
  const tensGone = on(4, 0.02, 0.3)
  // Two ones to start with, then ten more from the ten that was swapped.
  const one = (index: number): Point => [330 + index % 4 * 34, 60 + Math.floor(index / 4) * 34]
  const block = { width: 26, height: 26, rx: 4 }
  return (
    <>
      <Text at={[150, 24]} size={20}>tens</Text><Text at={[394, 24]} size={20}>ones</Text>
      {range(4).map((ten) => {
        const going = ten >= 2 ? tensGone : 0
        return (
          <g key={ten} transform={`translate(0 ${going * 40})`} opacity={1 - going}>
            {range(10).map((part) => <rect key={part} x={60 + ten * 38} y={48 + part * 20} width="26" height="20" fill={BLUE} />)}
          </g>
        )
      })}
      {range(10).map((part) => {
        const [x, y] = between([60 + 4 * 38, 48 + part * 20], one(part + 2), swapped)
        const going = part + 2 >= 5 ? onesGone : 0
        return <rect key={part} x={x} y={y + going * 40} {...block} rx={4 * swapped} height={mix(20, 26, swapped)} opacity={1 - going} fill={swapped > 0 ? SUN : BLUE} />
      })}
      {range(2).map((index) => <rect key={index} x={one(index)[0]} y={one(index)[1]} {...block} fill={SUN} />)}
      <Text at={[400, 214]} size={24} colour={RED} show={on(1, 0.45, 0.6) * (1 - on(2, 0, 0.12))}>only 2, but we need 7</Text>
      <g>
        <Text at={[535, 90]} size={38}>5</Text><Text at={[575, 90]} size={38}>2</Text>
        <line x1="519" x2="551" y1="106" y2="74" stroke={RED} opacity={on(2, 0.45, 0.6)} />
        <line x1="559" x2="591" y1="106" y2="74" stroke={RED} opacity={on(2, 0.45, 0.6)} />
        <Text at={[533, 52]} colour={RED} show={on(2, 0.65, 0.78)}>4</Text><Text at={[580, 52]} colour={RED} show={on(2, 0.8, 0.92)}>12</Text>
        <Text at={[500, 134]} size={38}>−</Text><Text at={[535, 134]} size={38}>2</Text><Text at={[575, 134]} size={38}>7</Text>
        <line x1="486" x2="600" y1="160" y2="160" />
        <Text at={[575, 188]} size={38} show={on(3, 0.7, 0.85)}>5</Text>
        <Text at={[535, 188]} size={38} show={on(4, 0.4, 0.55)}>2</Text>
      </g>
      <Text at={[320, 316]} size={34} show={on(4, 0.7, 0.85)}>52 − 27 = 25</Text>
    </>
  )
}

const halfOfIt = (on: On) => {
  const [left, top, wide, high, lean] = [110, 50, 340, 204, 90]
  const base = top + high
  const slid = on(1, 0.25, 0.6) * (1 - on(3, 0, 0.18))
  const apart = on(3, 0.55, 0.75)
  const halved = on(4, 0.02, 0.2)
  const cut = on(1, 0.02, 0.2) * (1 - on(3, 0.1, 0.2))
  const across = on(3, 0.25, 0.5)
  const whole: Point[] = [[left, base], [left + lean, top], [left + lean + wide, top], [left + wide, base]]
  const triangle: Point[] = [whole[0], whole[1], whole[3]]
  const other: Point[] = [whole[1], whole[2], whole[3]]
  return (
    <>
      {across < 1 && (
        <>
          <polygon points={path([[left + lean, top], whole[2], whole[3], [left + lean, base]])} fill={CORAL} stroke="none" />
          <polygon points={path([whole[0], whole[1], [left + lean, base]].map(([x, y]) => [x + slid * wide, y]))} fill={cut > 0 ? SUN : CORAL} strokeOpacity={cut} />
          {slid === 0 ? <polygon points={path(whole)} fill="none" /> : (
            <>
              <polyline points={path([whole[1], whole[2], whole[3], [left + lean, base]])} fill="none" />
              <line x1={left + lean} x2={left + lean} y1={top} y2={base} />
            </>
          )}
        </>
      )}
      {across > 0 && (
        <>
          <polygon points={path(other)} fill={SUN} opacity={across * (1 - 0.75 * halved)} transform={`translate(${apart * 26} ${apart * -10})`} />
          <polygon points={path(triangle)} fill={CORAL} opacity={across} />
        </>
      )}
      <g opacity={1 - on(1, 0, 0.1) + on(4, 0.02, 0.2)}>
        <line x1={left + lean} x2={left + lean} y1={top} y2={base} strokeDasharray="8 7" strokeWidth={3 + 4 * on(5, 0.1, 0.3)} stroke={on(5) > 0 ? RED : INK} />
        <polyline points={path([[left + lean + 16, base], [left + lean + 16, base - 16], [left + lean, base - 16]])} fill="none" strokeWidth="2" />
      </g>
      <Text at={[left + lean + 46, 160]} show={on(0, 0.75, 0.9)}>6 cm</Text>
      <Text at={[left + wide / 2 + slid * lean, 278]} show={on(0, 0.4, 0.55)}>10 cm</Text>
      <g opacity={on(5, 0.5, 0.65)}>
        <line x1={left} y1={base} x2={left + lean} y2={top} stroke={RED} strokeWidth="3" />
        <path d="M128 118 164 154M164 118 128 154" stroke={RED} strokeWidth="6" strokeLinecap="round" />
      </g>
      <Text at={[320, 326]} size={30} show={on(2, 0.45, 0.6) * (1 - on(4, 0, 0.1))}>10 × 6 = 60 cm²</Text>
      <Text at={[320, 326]} size={30} show={on(4, 0.35, 0.5)}>10 × 6 ÷ 2 = 30 cm²</Text>
    </>
  )
}

const threeCorners = (on: On) => {
  // Angles of 50, 60 and 70 degrees, so the sides are drawn to those exactly.
  const base = 262
  const [a, b]: Point[] = [[170, base], [450, base]]
  const slope = (degrees: number) => Math.tan(degrees * Math.PI / 180)
  const along = slope(60) / (slope(50) + slope(60))
  const c: Point = [a[0] + 280 * along, base - 280 * along * slope(50)]
  const torn = on(1, 0.1, 0.8)
  const joined = on(2, 0.05, 0.55)
  const meet: Point = [310, 200]
  const far = 62
  const corners = [
    { at: a, from: 0, size: 50, away: [-34, 16], turn: 0, fill: CORAL },
    { at: c, from: 230, size: 70, away: [0, -26], turn: -180, fill: SUN },
    { at: b, from: 120, size: 60, away: [34, 16], turn: 0, fill: BLUE },
  ]
  return (
    <>
      <polygon points={path([a, b, c])} fill="#fff" opacity={1 - 0.7 * torn - 0.3 * joined} />
      {corners.map(({ at, from, size, away, turn, fill }) => {
        const [x, y] = between([at[0] + away[0] * torn, at[1] + away[1] * torn], meet, joined)
        const start = from + turn * joined
        const [first, second] = [towards([x, y], start, far), towards([x, y], start + size, far)]
        return (
          <g key={size}>
            <path d={`M${x} ${y} L${first} A${far} ${far} 0 0 0 ${second}Z`} fill={fill} />
            <Text at={towards([x, y], start + size / 2, 40)} size={19} show={on(0, 0.4, 0.7)}>{size}°</Text>
          </g>
        )
      })}
      <line x1={310 - 170 * on(2, 0.6, 0.85)} x2={310 + 170 * on(2, 0.6, 0.85)} y1="200" y2="200" stroke={RED} strokeWidth="5" opacity={on(2, 0.6, 0.65)} />
      <Text at={[310, 236]} size={30} colour={RED} show={on(3, 0.15, 0.3)}>180°</Text>
      <Text at={[310, 288]} size={28} show={on(4, 0.35, 0.45)}>50 + 60 = 110</Text>
      <Text at={[310, 326]} size={28} show={on(4, 0.72, 0.85)}>180 − 110 = 70</Text>
    </>
  )
}

const matchThePieces = (on: On) => {
  const [x, width, height] = [140, 360, 64]
  const cut = on(1, 0.55, 0.9)
  const sixth = width / 6
  const together = on(3, 0.08, 0.35)
  const bar = (y: number, whole: number, sixths: number, colour: string) => (
    <>
      <Bar x={x} y={y} width={width} height={height} cuts={evenly(whole)}>
        <rect x={x} y={y} width={sixth * sixths} height={height} fill={colour} stroke="none" />
        {cut > 0 && range(5).map((index) => <line key={index} x1={x + sixth * (index + 1)} x2={x + sixth * (index + 1)} y1={y} y2={y + height * cut} strokeWidth="3" strokeDasharray="7 5" />)}
      </Bar>
      <g opacity={1 - on(2, whole === 2 ? 0.02 : 0.5, whole === 2 ? 0.12 : 0.6)}><Fraction at={[90, y + height / 2]} top="1" bottom={whole} size={30} /></g>
      <Fraction at={[90, y + height / 2]} top={sixths} bottom="6" size={30} colour={RED} line={on(2, whole === 2 ? 0.2 : 0.65, whole === 2 ? 0.3 : 0.75)} showTop={on(2, whole === 2 ? 0.2 : 0.65, whole === 2 ? 0.3 : 0.75)} showBottom={on(2, whole === 2 ? 0.2 : 0.65, whole === 2 ? 0.3 : 0.75)} />
    </>
  )
  return (
    <>
      {bar(20, 2, 3, CORAL)}
      <Text at={[36, 98]} size={34}>+</Text>
      {bar(110, 3, 2, BLUE)}
      {together > 0 && (
        <g opacity={together}>
          <Bar x={x} y={210} width={width} height={height} cuts={evenly(6)}>
            {range(5).map((index) => {
              const [startX, startY] = index < 3 ? [x + index * sixth, 20] : [x + (index - 3) * sixth, 110]
              return <rect key={index} x={mix(startX, x + index * sixth, together)} y={mix(startY, 210, together)} width={sixth} height={height} fill={index < 3 ? CORAL : BLUE} />
            })}
          </Bar>
          <Text at={[36, 242]} size={34}>=</Text>
          {range(5).map((index) => <Text key={index} at={[x + sixth * (index + 0.5), 242]} size={22} show={nth(on, 3, index, 5, 0.36, 0.56)}>{index + 1}</Text>)}
        </g>
      )}
      <Fraction at={[90, 242]} top="5" bottom="6" size={30} colour={RED} line={on(3, 0.8, 0.9)} showTop={on(3, 0.8, 0.9)} showBottom={on(3, 0.8, 0.9)} />
      <g opacity={on(4, 0.02, 0.15)}>
        <Text at={[280, 322]} size={26}>5 out of 12</Text>
        <line x1="204" x2="356" y1="322" y2="322" stroke={RED} strokeWidth="4" />
      </g>
    </>
  )
}

const tenFirst = (on: On) => {
  const [x, y, width, height] = [40, 90, 560, 86]
  const tenth = width / 10
  const thirty = on(2, 0.05, 0.4)
  const five = on(3, 0.1, 0.4)
  return (
    <>
      <Text at={[320, 40]} size={30}>35% of 80</Text>
      <Bar x={x} y={y} width={width} height={height} cuts={evenly(10)} cut={on(1, 0.05, 0.35)}>
        <rect x={x} y={y} width={tenth * 3 * thirty} height={height} fill={CORAL} stroke="none" />
        <rect x={x + tenth * 3} y={y} width={tenth / 2 * five} height={height} fill={SUN} stroke="none" />
      </Bar>
      {on(3) > 0 && <line x1={x + tenth * 3.5} x2={x + tenth * 3.5} y1={y} y2={y + height * on(3, 0.02, 0.15)} strokeDasharray="7 5" />}
      <Text at={[320, 133]} size={34} show={on(0, 0.7, 0.85) * (1 - on(1, 0, 0.1))}>80</Text>
      {range(10).map((index) => <Text key={index} at={[x + tenth * (index + 0.5), 196]} size={17} show={on(1, 0.35, 0.5)}>10%</Text>)}
      {range(10).map((index) => index !== 3 && <Text key={index} at={[x + tenth * (index + 0.5), 133]} show={on(1, 0.75, 0.9)}>8</Text>)}
      <Text at={[x + tenth * 3.5, 133]} show={on(1, 0.75, 0.9) * (1 - on(3, 0, 0.1))}>8</Text>
      <Text at={[x + tenth * 3.25, 133]} size={22} show={on(3, 0.6, 0.75)}>4</Text>
      <Text at={[210, 254]} size={26} show={on(2, 0.45, 0.6)}>30% is 3 × 8 = 24</Text>
      <Text at={[474, 254]} size={26} show={on(3, 0.6, 0.75)}>5% is 4</Text>
      <Text at={[320, 316]} size={34} colour={RED} show={on(4, 0.45, 0.65)}>24 + 4 = 28</Text>
    </>
  )
}

const inSets = (on: On) => {
  const sets = on(2, 0.35, 0.9)
  const [reds, blues] = [on(3, 0.05, 0.2), on(4, 0.05, 0.15)]
  const colours = [CORAL, CORAL, CORAL, BLUE, BLUE]
  return (
    <>
      <Text at={[320, 28]} size={28}>red : blue = 3 : 2</Text>
      {range(4).map((set) => {
        const show = set === 0 ? 1 : Math.min(1, Math.max(0, sets * 3 - (set - 1)))
        return (
          <g key={set} opacity={show}>
            <rect x="90" y={56 + set * 54} width="290" height="46" rx="23" fill="#fff" opacity={on(1, 0.05, 0.3)} />
            {colours.map((colour, bead) => {
              const lit = bead < 3 ? reds : blues
              return <circle key={bead} cx={122 + bead * 56} cy={79 + set * 54} r="17" fill={colour} strokeWidth={3 + 2 * lit} opacity={set > 0 ? 1 : on(0, bead < 3 ? 0.55 : 0.8, bead < 3 ? 0.7 : 0.95)} />
            })}
          </g>
        )
      })}
      <Text at={[446, 79]} size={24} show={on(1, 0.5, 0.7)}>5 beads</Text>
      <Text at={[500, 150]} size={26} show={on(2, 0.68, 0.8)}>20 ÷ 5 = 4 sets</Text>
      <Text at={[500, 196]} size={26} colour={RED} show={on(3, 0.45, 0.6)}>4 × 3 = 12 red</Text>
      <Text at={[500, 236]} size={26} show={on(4, 0.3, 0.42)}>4 × 2 = 8 blue</Text>
      <Text at={[320, 318]} size={30} show={on(4, 0.62, 0.75)}>12 + 8 = 20 ✓</Text>
    </>
  )
}

const DRAWN: Record<string, (on: On) => ReactNode> = {
  'y3-shaded': whatItSays,
  'y3-equal': sameAmount,
  'y3-clock': pastAndTo,
  'y3-perimeter': allTheWay,
  'y3-subtract': swapATen,
  'y6-area': halfOfIt,
  'y6-angles': threeCorners,
  'y6-fraction-add': matchThePieces,
  'y6-percent': tenFirst,
  'y6-ratio': inSets,
}

/** What is on screen at any moment, worked out from how far each part of the film has got. */
export function FilmArt({ film, on }: { film: string; on: On }) {
  return <svg viewBox="0 0 640 360" aria-hidden="true">{DRAWN[film](on)}</svg>
}
