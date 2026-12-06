'use client'

import { useState, useEffect, useRef } from 'react'
import ChatMarkdown from '@/components/chat/ChatMarkdown'
import PendingOrderCard from '@/components/chat/PendingOrderCard'
import { triggerResearch } from '@/lib/api/research'
import { createSseConnection } from '@/lib/sse/client'
import { useCancelPendingOrder, useConfirmPendingOrder, usePendingOrder } from '@/hooks/useChat'

interface ResearchAgentBodyProps {
  symbol: string
  // Optional research question (typed or spoken) and uploaded chart/PDF ids for the specialists.
  // Read once when the run starts; remount with a new `key` to start another run.
  objective?: string
  attachmentIds?: string[]
}

interface TraceEvent {
  step: string
  message: string
  // Which agent produced the step: supervisor, chart_vision, document_analyst, market_data,
  // verifier. Older backends omit it.
  agent?: string
}

// Visual treatment per phase the agents emit (planning/plan, tool_call, observation, replan,
// validate, awaiting_approval, final, saving_report, complete, error, plus handoff,
// specialist_start, specialist_result and verification from the specialists) - see
// AgentTraceRecorder.TraceEvent.
const STEP_STYLES: Record<string, { label: string; dotClass: string }> = {
  planning: { label: 'Planning', dotClass: 'bg-[var(--color-accent-blue)]' },
  plan: { label: 'Plan', dotClass: 'bg-[var(--color-accent-blue)]' },
  tool_call: { label: 'Tool call', dotClass: 'bg-[var(--color-text-secondary)]' },
  observation: { label: 'Observation', dotClass: 'bg-[var(--color-profit)]' },
  replan: { label: 'Replanning', dotClass: 'bg-[var(--color-warning)]' },
  validate: { label: 'Validating', dotClass: 'bg-[var(--color-accent-blue)]' },
  awaiting_approval: { label: 'Awaiting approval', dotClass: 'bg-[var(--color-warning)]' },
  final: { label: 'Final report', dotClass: 'bg-[var(--color-profit)]' },
  saving_report: { label: 'Saving', dotClass: 'bg-[var(--color-accent-blue)]' },
  handoff: { label: 'Handoff', dotClass: 'bg-[var(--color-accent-blue)]' },
  specialist_start: { label: 'Working', dotClass: 'bg-[var(--color-text-secondary)]' },
  specialist_result: { label: 'Result', dotClass: 'bg-[var(--color-profit)]' },
  verification: { label: 'Verification', dotClass: 'bg-[var(--color-text-secondary)]' },
}

const AGENT_LABELS: Record<string, string> = {
  supervisor: 'Supervisor',
  chart_vision: 'Chart Vision',
  document_analyst: 'Document Analyst',
  portfolio_extractor: 'Portfolio Extractor',
  market_data: 'Market Data',
  verifier: 'Verifier',
}

// Verifier rows start with the claim's status; colour them so contradictions stand out.
function verificationTone(message: string): { dotClass: string; textClass: string } {
  if (message.startsWith('CONFIRMED')) {
    return { dotClass: 'bg-[var(--color-profit)]', textClass: 'text-[var(--color-profit)]' }
  }
  if (message.startsWith('CONTRADICTED')) {
    return { dotClass: 'bg-[var(--color-loss)]', textClass: 'text-[var(--color-loss)]' }
  }
  return {
    dotClass: 'bg-[var(--color-warning)]',
    textClass: 'text-[var(--color-text-secondary)]',
  }
}

function AgentChip({ agent }: { agent: string }) {
  const isSupervisor = agent === 'supervisor'
  return (
    <span
      className={`rounded-full px-2 py-0.5 text-[10px] font-semibold normal-case ${
        isSupervisor
          ? 'bg-[var(--color-sidebar-hover)] text-[var(--color-text-secondary)]'
          : 'bg-[var(--color-accent-light)] text-[var(--color-accent-blue)]'
      }`}
    >
      {AGENT_LABELS[agent] ?? agent.replace(/_/g, ' ')}
    </span>
  )
}

// Steps whose message is the model's own prose (often markdown: bold, lists, tables).
const PROSE_STEPS = new Set(['plan', 'final', 'specialist_result', 'awaiting_approval'])
// Steps shaped "toolName -> output" (observations) or "toolName(args)" (tool calls).
const TOOL_OUTPUT_STEPS = new Set(['observation', 'replan'])

function looksLikeJson(text: string) {
  const t = text.trimStart()
  return t.startsWith('{') || t.startsWith('[')
}

function JsonPreview({ text }: { text: string }) {
  return (
    <pre className="mt-1 max-h-40 overflow-auto rounded-md bg-[var(--color-sidebar-hover)] p-2 font-mono text-xs leading-relaxed break-all whitespace-pre-wrap text-[var(--color-text-secondary)]">
      {text}
    </pre>
  )
}

function ToolName({ name }: { name: string }) {
  return (
    <code className="rounded bg-[var(--color-sidebar-hover)] px-1.5 py-0.5 font-mono text-xs text-[var(--color-text-primary)]">
      {name}
    </code>
  )
}

function TraceMessage({ step, message }: { step: string; message: string }) {
  if (PROSE_STEPS.has(step)) {
    return (
      <div className="mt-0.5 text-sm text-[var(--color-text-primary)]">
        <ChatMarkdown content={message} />
      </div>
    )
  }
  if (TOOL_OUTPUT_STEPS.has(step)) {
    const arrow = message.indexOf(' -> ')
    if (arrow > 0) {
      const output = message.slice(arrow + 4)
      return (
        <div className="mt-0.5 text-sm text-[var(--color-text-primary)]">
          <ToolName name={message.slice(0, arrow)} />
          {looksLikeJson(output) ? (
            <JsonPreview text={output} />
          ) : (
            <div className="mt-1 border-l-2 border-[var(--color-border)] pl-3">
              <ChatMarkdown content={output} />
            </div>
          )}
        </div>
      )
    }
  }
  if (step === 'tool_call') {
    const paren = message.indexOf('(')
    if (paren > 0 && message.endsWith(')')) {
      return (
        <div className="mt-0.5 text-sm">
          <ToolName name={message.slice(0, paren)} />
          <JsonPreview text={message.slice(paren + 1, -1)} />
        </div>
      )
    }
  }
  return null
}

function stepStyle(step: string) {
  return (
    STEP_STYLES[step] ?? {
      label: step.replace(/_/g, ' '),
      dotClass: 'bg-[var(--color-accent-blue)]',
    }
  )
}

export default function ResearchAgentBody({
  symbol,
  objective,
  attachmentIds,
}: ResearchAgentBodyProps) {
  const startInputs = useRef({ objective, attachmentIds })
  const [sessionId, setSessionId] = useState<string | null>(null)
  const [traces, setTraces] = useState<TraceEvent[]>([])
  const [status, setStatus] = useState<'idle' | 'running' | 'completed' | 'error'>('idle')
  const [error, setError] = useState<string | null>(null)
  const { data: pendingOrder } = usePendingOrder()
  const confirmOrder = useConfirmPendingOrder()
  const cancelOrder = useCancelPendingOrder()
  const awaitingApproval =
    traces.length > 0 && traces[traces.length - 1].step === 'awaiting_approval'

  useEffect(() => {
    const startResearch = async () => {
      try {
        setStatus('running')
        const { objective: goal, attachmentIds: ids } = startInputs.current
        const { sessionId: newSessionId } = await triggerResearch(symbol, goal, ids)
        setSessionId(newSessionId)
      } catch (err) {
        setStatus('error')
        setError(err instanceof Error ? err.message : 'Failed to start research')
      }
    }

    void startResearch()
  }, [symbol])

  useEffect(() => {
    if (!sessionId) return

    const eventSource = createSseConnection(`/api/v1/agent/trace/${sessionId}`)

    eventSource.addEventListener('trace', (e) => {
      try {
        const data = JSON.parse(e.data) as TraceEvent
        setTraces((prev) => [...prev, data])

        if (data.step === 'complete') {
          setStatus('completed')
          eventSource.close()
        } else if (data.step === 'error') {
          setStatus('error')
          setError(data.message)
          eventSource.close()
        }
      } catch (err) {
        console.error('Failed to parse SSE event', err)
      }
    })

    eventSource.onerror = () => {
      eventSource.close()
    }

    return () => {
      eventSource.close()
    }
  }, [sessionId])

  return (
    <div className="flex-1 overflow-y-auto">
      {status === 'error' && (
        <div className="mb-4 rounded-md bg-[var(--color-loss)]/10 p-4 text-[var(--color-loss)]">
          {error}
        </div>
      )}

      <div className="space-y-4">
        {traces.map((trace, i) => {
          const { label, dotClass: stepDot } = stepStyle(trace.step)
          const tone = trace.step === 'verification' ? verificationTone(trace.message) : null
          const dotClass = tone?.dotClass ?? stepDot
          const isSpecialist = trace.agent && trace.agent !== 'supervisor'
          return (
            <div key={i} className={`flex items-start gap-3 ${isSpecialist ? 'pl-5' : ''}`}>
              <div className="mt-1 flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-[var(--color-accent-blue)]/20">
                <div className={`h-2 w-2 rounded-full ${dotClass}`} />
              </div>
              <div className="min-w-0">
                <span className="flex items-center gap-2 text-xs font-semibold uppercase text-[var(--color-accent-blue)]">
                  {label}
                  {trace.agent && <AgentChip agent={trace.agent} />}
                </span>
                {(tone === null && <TraceMessage step={trace.step} message={trace.message} />) || (
                  <span
                    className={`break-words text-sm ${tone?.textClass ?? 'text-[var(--color-text-primary)]'}`}
                  >
                    {trace.message}
                  </span>
                )}
              </div>
            </div>
          )
        })}

        {awaitingApproval && pendingOrder && pendingOrder.source === 'AGENT' && (
          <PendingOrderCard
            order={pendingOrder}
            onAccept={() => confirmOrder.mutate()}
            onReject={() => cancelOrder.mutate()}
            isSubmitting={confirmOrder.isPending || cancelOrder.isPending}
          />
        )}

        {status === 'running' && (
          <div className="flex items-center gap-3">
            <div className="mt-1 flex h-4 w-4 shrink-0 animate-pulse items-center justify-center rounded-full bg-gray-500/20">
              <div className="h-2 w-2 rounded-full bg-gray-500" />
            </div>
            <div className="flex items-center gap-2">
              <div
                className="h-1.5 w-1.5 animate-bounce rounded-full bg-[var(--color-text-secondary)]"
                style={{ animationDelay: '0ms' }}
              />
              <div
                className="h-1.5 w-1.5 animate-bounce rounded-full bg-[var(--color-text-secondary)]"
                style={{ animationDelay: '150ms' }}
              />
              <div
                className="h-1.5 w-1.5 animate-bounce rounded-full bg-[var(--color-text-secondary)]"
                style={{ animationDelay: '300ms' }}
              />
            </div>
          </div>
        )}

        {status === 'completed' && (
          <div className="mt-6 rounded-lg bg-[var(--color-profit)]/10 p-4 text-center text-sm font-medium text-[var(--color-profit)]">
            Research report successfully generated and saved to your notes!
          </div>
        )}
      </div>
    </div>
  )
}
