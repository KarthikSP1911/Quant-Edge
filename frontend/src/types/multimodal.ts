export type AttachmentKind = 'CHART_IMAGE' | 'DOCUMENT' | 'PORTFOLIO_SCREENSHOT'

// Mirrors the backend's AttachmentResponse.
export interface Attachment {
  id: string
  kind: AttachmentKind
  mimeType: string
  originalFilename: string | null
  sizeBytes: number
  pageCount: number | null
  hasText: boolean
  createdAt: string
}

export type HoldingStatus = 'CONFIRMED' | 'NEEDS_REVIEW'

// Mirrors the backend's PortfolioImportResponse.ImportedHolding.
export interface ImportedHolding {
  rawName: string
  symbol: string | null
  companyName: string | null
  quantity: number | null
  avgCost: number | null
  status: HoldingStatus
  notes: string[]
}

export interface PortfolioImportResult {
  attachmentId: string
  currency: string | null
  confidence: number | null
  holdings: ImportedHolding[]
}
