'use client'

import { useEffect, useRef, useState } from 'react'
import { animate, useReducedMotion } from 'framer-motion'

interface AnimatedNumberProps {
  value: number
  /** Must be stable (a module-level function), or the count restarts on every render. */
  format: (value: number) => string
  duration?: number
  className?: string
  style?: React.CSSProperties
}

/**
 * Counts up to a number, and from the old value to the new one when it changes. The text is
 * written straight to the DOM on each frame, so the count doesn't re-render React. With reduced
 * motion it just shows the number.
 */
export default function AnimatedNumber({
  value,
  format,
  duration = 0.8,
  className,
  style,
}: AnimatedNumberProps) {
  const ref = useRef<HTMLSpanElement>(null)
  const from = useRef(0)
  const reduceMotion = useReducedMotion()
  // React renders this text once; after that only the effect below writes to the span.
  const [initialText] = useState(() => format(reduceMotion ? value : 0))

  useEffect(() => {
    const el = ref.current
    if (!el) return
    if (reduceMotion) {
      el.textContent = format(value)
      from.current = value
      return
    }
    const controls = animate(from.current, value, {
      duration,
      ease: 'easeOut',
      onUpdate: (latest) => {
        el.textContent = format(latest)
      },
    })
    from.current = value
    return () => controls.stop()
  }, [value, format, duration, reduceMotion])

  return (
    <span ref={ref} className={className} style={style}>
      {initialText}
    </span>
  )
}
