'use client'

import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { toast } from 'sonner'
import { transcribeVoice } from '@/lib/api/multimodal'

const MAX_RECORDING_MS = 60_000

// Browser support never changes after load, so there is nothing to subscribe to. The server
// snapshot is false, so the button only appears after hydration.
const noSubscribe = () => () => {}
const canRecord = () =>
  typeof window.MediaRecorder !== 'undefined' && !!navigator.mediaDevices?.getUserMedia

interface VoiceButtonProps {
  onTranscript: (text: string) => void
  disabled?: boolean
}

// Records a short spoken question and hands back its transcript. Speech-to-text is only an input
// method: the text lands in the input box for the user to check before sending, and audio is
// never stored. Hidden when the browser can't record.
export default function VoiceButton({ onTranscript, disabled }: VoiceButtonProps) {
  const supported = useSyncExternalStore(noSubscribe, canRecord, () => false)
  const [state, setState] = useState<'idle' | 'recording' | 'transcribing'>('idle')
  const recorderRef = useRef<MediaRecorder | null>(null)
  const timeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null)

  useEffect(() => {
    return () => {
      if (timeoutRef.current) clearTimeout(timeoutRef.current)
      recorderRef.current?.stream.getTracks().forEach((t) => t.stop())
    }
  }, [])

  if (!supported) return null

  const start = async () => {
    let stream: MediaStream
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true })
    } catch {
      toast.error('Microphone access was denied.')
      return
    }
    const recorder = new MediaRecorder(stream)
    const chunks: BlobPart[] = []
    recorder.ondataavailable = (e) => {
      if (e.data.size > 0) chunks.push(e.data)
    }
    recorder.onstop = async () => {
      stream.getTracks().forEach((t) => t.stop())
      if (timeoutRef.current) clearTimeout(timeoutRef.current)
      setState('transcribing')
      try {
        const text = await transcribeVoice(new Blob(chunks, { type: recorder.mimeType }))
        if (text) onTranscript(text)
        else toast.error('No speech was detected.')
      } catch (err) {
        toast.error(err instanceof Error ? err.message : 'Transcription failed.')
      } finally {
        setState('idle')
      }
    }
    recorderRef.current = recorder
    recorder.start()
    setState('recording')
    timeoutRef.current = setTimeout(
      () => recorder.state === 'recording' && recorder.stop(),
      MAX_RECORDING_MS,
    )
  }

  const stop = () => {
    if (recorderRef.current?.state === 'recording') recorderRef.current.stop()
  }

  const recording = state === 'recording'
  return (
    <button
      type="button"
      onClick={recording ? stop : () => void start()}
      disabled={disabled || state === 'transcribing'}
      aria-label={recording ? 'Stop recording' : 'Ask by voice'}
      aria-pressed={recording}
      title={recording ? 'Stop recording' : 'Ask by voice'}
      className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-md border transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${
        recording
          ? 'animate-pulse border-[var(--color-loss)] bg-[var(--color-loss)]/10 text-[var(--color-loss)]'
          : 'border-[var(--color-border)] text-[var(--color-text-secondary)] hover:bg-[var(--color-sidebar-hover)] hover:text-[var(--color-text-primary)]'
      }`}
    >
      {state === 'transcribing' ? (
        <span className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-[var(--color-accent-blue)] border-t-transparent" />
      ) : recording ? (
        <span className="h-3 w-3 rounded-sm bg-[var(--color-loss)]" />
      ) : (
        <svg
          viewBox="0 0 24 24"
          className="h-4 w-4"
          fill="none"
          stroke="currentColor"
          strokeWidth={2}
          aria-hidden
        >
          <rect x="9" y="2" width="6" height="12" rx="3" />
          <path d="M5 10a7 7 0 0 0 14 0M12 17v5M8 22h8" />
        </svg>
      )}
    </button>
  )
}
