'use client'

import { useCallback, useState } from 'react'
import { toast } from 'sonner'
import { attachmentKindFor, uploadAttachment } from '@/lib/api/multimodal'
import type { Attachment } from '@/types/multimodal'

export const MAX_ATTACHMENTS = 5

// Holds the attachments staged for one message or research run. Files upload as soon as they're
// picked, so the ids are ready when the user hits send.
export function useAttachmentUploads(initial: Attachment[] = []) {
  const [attachments, setAttachments] = useState<Attachment[]>(initial)
  const [uploading, setUploading] = useState(0)

  const addFiles = useCallback(
    async (files: FileList | File[]) => {
      const list = Array.from(files)
      const room = MAX_ATTACHMENTS - attachments.length
      if (list.length > room) {
        toast.error(`You can attach up to ${MAX_ATTACHMENTS} files.`)
      }
      for (const file of list.slice(0, Math.max(0, room))) {
        const kind = attachmentKindFor(file)
        if (!kind) {
          toast.error(`${file.name}: only PNG, JPEG or PDF files can be attached.`)
          continue
        }
        setUploading((n) => n + 1)
        try {
          const uploaded = await uploadAttachment(file, kind)
          setAttachments((prev) =>
            prev.some((a) => a.id === uploaded.id) ? prev : [...prev, uploaded],
          )
        } catch (err) {
          toast.error(err instanceof Error ? err.message : `Could not upload ${file.name}`)
        } finally {
          setUploading((n) => n - 1)
        }
      }
    },
    [attachments.length],
  )

  const add = useCallback((attachment: Attachment) => {
    setAttachments((prev) =>
      prev.some((a) => a.id === attachment.id) ? prev : [...prev, attachment],
    )
  }, [])

  const remove = useCallback((id: string) => {
    setAttachments((prev) => prev.filter((a) => a.id !== id))
  }, [])

  const clear = useCallback(() => setAttachments([]), [])

  return { attachments, uploading: uploading > 0, addFiles, add, remove, clear }
}
