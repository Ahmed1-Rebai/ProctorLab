import { CameraIcon, CompassIcon, RotateCcwIcon } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { ProblemMessage } from '@proctorlab/ui/components/ProblemMessage'
import { Button } from '@proctorlab/ui/components/button'
import { cn } from '@proctorlab/ui/lib/utils'
import { isDone, sendRoom, type CheckView, type Progress, type RoomSide } from './api'
import { cameraPossible, useCamera } from './camera'
import { askForCompass, compassNeedsPermission, turnBetween, useHeading } from './compass'
import { fromFile, grab } from './photos'
import type { StepProps } from './SelfieStep'
import { boxesOf, CheckedPhoto, FileCapture, MainButton, Shell, Verdict, Viewfinder } from './ui'

/** The sides in the order they are taken; each wall a quarter turn to the right of the one before. */
const SIDES: { side: RoomSide; title: string; text: string; quarterTurns?: number }[] = [
  {
    side: 'NORTH',
    title: 'The wall in front of you',
    text: 'Stand behind your chair and photograph the wall your desk faces, with your computer in front of it.',
    quarterTurns: 0,
  },
  { side: 'EAST', title: 'The wall to your right', text: 'Turn a quarter turn to your right and photograph that wall, from floor to ceiling.', quarterTurns: 1 },
  { side: 'SOUTH', title: 'The wall behind you', text: 'Turn again: the wall behind your chair, with the door if it is there.', quarterTurns: 2 },
  { side: 'WEST', title: 'The wall to your left', text: 'Turn once more and photograph the last wall.', quarterTurns: 3 },
  {
    side: 'DESK',
    title: 'Your desk',
    text: 'From above: the whole desk and everything on it. Only the exam computer may have a screen.',
  },
]

/** Names of what the server finds, as the candidate would say them. */
const LABELS: Record<string, string> = {
  person: 'Person',
  'cell phone': 'Phone',
  book: 'Book or notes',
  remote: 'Device',
  tv: 'Screen',
  laptop: 'Computer',
}

/** The room: four walls and the desk, each photo checked for people, phones, screens and notes before the next. */
export function RoomStep({ exam, steps, step, onDone, progress }: StepProps & { progress: Progress }) {
  const live = cameraPossible()
  const sides = SIDES.filter(({ side }) => progress.required.includes(`ROOM_${side}`))
  const [index, setIndex] = useState(() => Math.max(0, sides.findIndex(({ side }) => !isDone(progress, `ROOM_${side}`))))
  const [sending, setSending] = useState(false)
  const [result, setResult] = useState<CheckView>()
  const [photo, setPhoto] = useState<string>()
  const [error, setError] = useState<unknown>()
  const [compass, setCompass] = useState(!compassNeedsPermission())
  const heading = useHeading(compass)
  const firstHeading = useRef<number>(undefined)
  const { videoRef, status } = useCamera('environment', live && !result && !sending)
  const fallback = !live || status === 'unavailable'
  const current = sides[index]

  useEffect(() => () => { if (photo) URL.revokeObjectURL(photo) }, [photo])

  async function send(blob: Blob) {
    setSending(true)
    setError(undefined)
    setPhoto(URL.createObjectURL(blob))
    try {
      const checked = await sendRoom(current.side, blob, heading)
      if (current.quarterTurns === 0 && heading !== undefined) firstHeading.current = heading
      setResult(checked)
    } catch (e) {
      setError(e)
      setPhoto(undefined)
    } finally {
      setSending(false)
    }
  }

  function next() {
    setResult(undefined)
    setPhoto(undefined)
    if (index + 1 < sides.length) setIndex(index + 1)
    else onDone()
  }

  function again() {
    setResult(undefined)
    setPhoto(undefined)
  }

  // Where to turn for this wall, once the first wall gave the starting direction.
  const target = firstHeading.current !== undefined && current.quarterTurns ? (firstHeading.current + current.quarterTurns * 90) % 360 : undefined
  const turn = target !== undefined && heading !== undefined ? turnBetween(heading, target) : undefined
  const nextTitle = sides[index + 1]?.title.replace(/^The /, 'the ').replace(/^Your /, 'your ')

  const footer = result ? (
    result.status === 'FAILED'
      ? <MainButton onClick={again}><RotateCcwIcon /> Take it again</MainButton>
      : <MainButton onClick={next}>{nextTitle ? `Next: ${nextTitle}` : 'Finish'}</MainButton>
  ) : fallback ? (
    <FileCapture facing="environment" disabled={sending} label={sending ? 'Checking…' : 'Take the photo'}
      onPhoto={async (file) => send(await fromFile(file))} />
  ) : (
    <MainButton disabled={status !== 'live' || sending} onClick={async () => {
      const video = videoRef.current
      if (video?.videoWidth) await send(await grab(video))
    }}>
      <CameraIcon /> {sending ? 'Checking…' : 'Take the photo'}
    </MainButton>
  )

  return (
    <Shell exam={exam} steps={steps} step={step} dark footer={footer}>
      <div className="mt-6 flex items-baseline justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">{current.title}</h1>
        <span className="shrink-0 text-sm text-muted-foreground tabular-nums">{index + 1} of {sides.length}</span>
      </div>
      {!result && <p className="mt-2 text-sm text-muted-foreground">{current.text}</p>}

      {result && photo ? (
        <CheckedPhoto src={photo} alt={current.title} boxes={boxesOf(result).map((b) => ({ ...b, label: LABELS[b.label] ?? b.label }))} />
      ) : sending && photo ? (
        <figure className="mt-4 overflow-hidden rounded-2xl bg-black">
          <img src={photo} alt="" className="block w-full animate-pulse opacity-70" />
        </figure>
      ) : !fallback && (
        <Viewfinder videoRef={videoRef} aspect="3 / 4">
          {turn !== undefined && <TurnGuide turn={turn} />}
        </Viewfinder>
      )}

      {!result && !compass && (
        <Button variant="ghost" size="sm" className="mt-3 self-start text-muted-foreground"
          onClick={async () => setCompass(await askForCompass())}>
          <CompassIcon /> Guide my turns with the compass
        </Button>
      )}

      {result && <Verdict check={result} passedText="Nothing to remove here" />}
      {error !== undefined && <div className="mt-4"><ProblemMessage error={error} /></div>}
    </Shell>
  )
}

/** An arrow showing which way to turn to face the next wall, and a tick once facing it. */
function TurnGuide({ turn }: { turn: number }) {
  const facing = Math.abs(turn) <= 20
  return (
    <div className={cn('absolute inset-x-0 top-4 mx-auto flex w-fit items-center gap-2 rounded-full px-4 py-2 text-sm font-medium backdrop-blur',
      facing ? 'bg-success/85 text-white' : 'bg-black/55 text-white')} aria-live="polite">
      <svg viewBox="0 0 24 24" className="size-5 transition-transform duration-200" style={{ transform: `rotate(${facing ? 0 : Math.sign(turn) * 90}deg)` }} aria-hidden="true">
        <path d={facing ? 'M5 12.5l4.5 4.5L19 7.5' : 'M12 4v16M12 4l-6 6M12 4l6 6'} fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
      </svg>
      {facing ? 'Facing the right wall' : `Turn ${Math.abs(Math.round(turn))}° to your ${turn > 0 ? 'right' : 'left'}`}
    </div>
  )
}
