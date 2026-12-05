import { apiRequest } from '@/lib/api/client'
import type { Attachment, AttachmentKind, PortfolioImportResult } from '@/types/multimodal'

// Uploads for the multimodal agents. The backend checks the real file type from its bytes, so the
// browser's declared MIME type is only a hint here.

export function uploadAttachment(
  file: Blob,
  kind: AttachmentKind,
  filename = 'upload',
): Promise<Attachment> {
  const form = new FormData()
  form.append('file', file, file instanceof File ? file.name : filename)
  form.append('kind', kind)
  return apiRequest<Attachment>('/api/v1/attachments', { method: 'POST', body: form })
}

export async function transcribeVoice(audio: Blob): Promise<string> {
  const form = new FormData()
  form.append('file', audio, 'voice')
  const { text } = await apiRequest<{ text: string }>('/api/v1/voice/transcribe', {
    method: 'POST',
    body: form,
  })
  return text
}

export function importPortfolioScreenshot(file: File): Promise<PortfolioImportResult> {
  const form = new FormData()
  form.append('file', file, file.name)
  return apiRequest<PortfolioImportResult>('/api/v1/portfolio/import-screenshot', {
    method: 'POST',
    body: form,
  })
}

export function attachmentKindFor(file: File): AttachmentKind | null {
  if (file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf')) {
    return 'DOCUMENT'
  }
  if (file.type === 'image/png' || file.type === 'image/jpeg') {
    return 'CHART_IMAGE'
  }
  return null
}
