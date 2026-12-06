'use client'

import { X } from 'lucide-react'
import ResearchAgentBody from '@/components/research/ResearchAgentBody'
import Modal from '@/components/ui/Modal'
import { DialogTitle } from '@/components/ui/dialog'

interface ResearchAgentPanelProps {
  symbol: string
  onClose: () => void
  objective?: string
  attachmentIds?: string[]
}

export default function ResearchAgentPanel({
  symbol,
  onClose,
  objective,
  attachmentIds,
}: ResearchAgentPanelProps) {
  return (
    <Modal
      onClose={onClose}
      closeOnOutsideClick={false}
      className="flex max-h-[90vh] flex-col sm:max-w-2xl"
    >
      <div className="flex items-center justify-between border-b border-[var(--color-border)] p-4">
        <DialogTitle className="text-lg font-semibold text-[var(--color-text-primary)]">
          Autonomous Research: {symbol}
        </DialogTitle>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close"
          className="flex h-8 w-8 items-center justify-center rounded-md text-[var(--color-text-secondary)] transition-colors hover:bg-[var(--color-sidebar-hover)] hover:text-[var(--color-text-primary)]"
        >
          <X className="size-4" />
        </button>
      </div>

      <div className="flex flex-1 flex-col overflow-hidden p-4">
        <ResearchAgentBody symbol={symbol} objective={objective} attachmentIds={attachmentIds} />
      </div>
    </Modal>
  )
}
