'use client'

import { X } from 'lucide-react'
import type { Attachment } from '@/types/multimodal'

const KIND_LABEL: Record<Attachment['kind'], string> = {
  CHART_IMAGE: 'Chart',
  DOCUMENT: 'PDF',
  PORTFOLIO_SCREENSHOT: 'Holdings',
}

interface AttachmentChipsProps {
  attachments: Attachment[]
  onRemove?: (id: string) => void
}

export default function AttachmentChips({ attachments, onRemove }: AttachmentChipsProps) {
  if (attachments.length === 0) return null

  return (
    <ul className="flex flex-wrap gap-2" aria-label="Attachments">
      {attachments.map((a) => (
        <li
          key={a.id}
          className="flex max-w-full items-center gap-1.5 rounded-full border border-[var(--color-border)] bg-[var(--color-accent-light)] py-1 pl-2.5 pr-1.5 text-xs text-[var(--color-text-primary)]"
        >
          <span className="font-semibold text-[var(--color-accent-blue)]">
            {KIND_LABEL[a.kind]}
          </span>
          <span className="truncate">
            {a.originalFilename ?? 'screenshot'}
            {a.pageCount ? ` · ${a.pageCount}p` : ''}
          </span>
          {onRemove && (
            <button
              type="button"
              onClick={() => onRemove(a.id)}
              aria-label={`Remove ${a.originalFilename ?? 'attachment'}`}
              className="flex h-4 w-4 items-center justify-center rounded-full text-[var(--color-text-secondary)] hover:bg-[var(--color-card-bg)] hover:text-[var(--color-text-primary)]"
            >
              <X className="size-3" />
            </button>
          )}
        </li>
      ))}
    </ul>
  )
}
