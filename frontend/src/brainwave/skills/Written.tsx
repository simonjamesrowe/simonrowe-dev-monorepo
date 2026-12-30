import { Fragment } from 'react'

const FRACTION = /\{([^/{}]+)\/([^/{}]+)\}/

/** Text with its fractions stacked. They arrive as {3/4}. */
export function MathsText({ text }: { text: string }) {
  // Splitting on two groups gives: text, top, bottom, text, top, bottom, text.
  const parts = text.split(new RegExp(FRACTION, 'g'))
  return (
    <>
      {parts.map((part, index) => index % 3 === 0
        ? <Fragment key={index}>{part}</Fragment>
        : index % 3 === 1 && <Stacked key={index} top={part} bottom={parts[index + 1]} />)}
    </>
  )
}

function Stacked({ top, bottom }: { top: string; bottom: string }) {
  return (
    <span className="bw-fraction">
      <span>{top}</span>
      {/* Read out, and copied, as 3/4. */}
      <span className="bw-hidden">/</span>
      <span>{bottom}</span>
    </span>
  )
}

/** A fraction being typed, such as 1 3/4, shown the way it is written. */
export function TypedFraction({ typed }: { typed: string }) {
  const match = /^\s*(?:(\d+)\s+)?(\d+)\s*\/\s*(\d+)\s*$/.exec(typed)
  return match && <p className="bw-typed">That’s <b>{match[1] && `${match[1]} `}<Stacked top={match[2]} bottom={match[3]} /></b></p>
}

const RULE = /^( *)(┌?─+)$/

/**
 * A written method on squared paper. Each digit has three characters, which is one square, and a
 * ruled line sits on the edge between two rows, as it would in a notepad.
 */
export function Layout({ layout }: { layout: string }) {
  const lines = layout.split('\n')
  const division = layout.includes('│')
  const answerLine = lines.map((line) => RULE.test(line)).lastIndexOf(true) + 1
  const takeAway = lines.findIndex((line) => line.trimStart().startsWith('−'))
  // What was carried goes under the answer, and what was swapped goes above the top number.
  const small = (index: number) => !division && (index > answerLine || index < takeAway - 1)
  return (
    <div className="bw-scroll">
      <div className={`bw-paper bw-working ${division ? 'bw-working--division' : ''}`} role="img" aria-label="The working, set out on squared paper">
        {lines.map((line, index) => {
          const rule = RULE.exec(line)
          if (rule) {
            return <hr key={index} style={{ marginLeft: `${rule[1].length + (rule[2].startsWith('┌') ? 0.5 : 0)}ch`, width: `${rule[2].length}ch` }} />
          }
          const [outside, inside] = line.split('│')
          return (
            <div key={index} className={small(index) ? 'bw-working__small' : ''}>
              {outside}{inside !== undefined && <><i className="bw-working__side" />{inside}</>}
            </div>
          )
        })}
      </div>
    </div>
  )
}
