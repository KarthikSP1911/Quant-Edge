'use client'

import { Dialog, DialogContent } from '@/components/ui/dialog'
import { cn } from '@/lib/cn'

interface ModalProps {
  onClose: () => void
  children: React.ReactNode
  className?: string
  /** False keeps the modal open on an outside click (Escape and the close button still close it). */
  closeOnOutsideClick?: boolean
}

/**
 * An always-open Radix dialog for components that mount when shown and call onClose to hide:
 * focus trap, Escape, scroll lock and enter/exit animation. Children must render a DialogTitle.
 */
export default function Modal({
  onClose,
  children,
  className,
  closeOnOutsideClick = true,
}: ModalProps) {
  return (
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open) onClose()
      }}
    >
      <DialogContent
        showCloseButton={false}
        aria-describedby={undefined}
        onInteractOutside={closeOnOutsideClick ? undefined : (e) => e.preventDefault()}
        className={cn(
          'gap-0 overflow-hidden rounded-xl border-[var(--color-border)] bg-[var(--color-card-bg)] p-0 shadow-2xl',
          className,
        )}
      >
        {children}
      </DialogContent>
    </Dialog>
  )
}
