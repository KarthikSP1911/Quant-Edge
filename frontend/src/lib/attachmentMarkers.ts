import type { AttachmentKind } from '@/types/multimodal'

// The backend appends one `[Attached KIND id=<uuid> "name"]` line per attachment to a chat message
// (ChatService), so the assistant can hand the file to a specialist on later turns. The UI shows
// those lines as chips instead of raw text.
const MARKER =
  /^\[Attached (CHART_IMAGE|DOCUMENT|PORTFOLIO_SCREENSHOT) id=([0-9a-f-]{36})(?: "(.*)")?\]$/

export interface AttachmentMarker {
  id: string
  kind: AttachmentKind
  filename: string | null
}

export function splitAttachmentMarkers(content: string): {
  text: string
  markers: AttachmentMarker[]
} {
  const markers: AttachmentMarker[] = []
  const kept: string[] = []
  for (const line of content.split('\n')) {
    const match = MARKER.exec(line.trim())
    if (match) {
      markers.push({ kind: match[1] as AttachmentKind, id: match[2], filename: match[3] ?? null })
    } else {
      kept.push(line)
    }
  }
  return { text: kept.join('\n').trimEnd(), markers }
}
