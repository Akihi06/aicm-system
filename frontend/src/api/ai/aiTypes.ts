export interface AiDraft {
  title: string
  description?: string | null
  dueDate?: string | null
  assigneeHint?: string | null
  tags?: string[] | null
  confidence?: number | null
}

export interface AiParseRequest {
  rawContent: string
}

export interface AiParseResult {
  success: boolean
  draft: AiDraft | null
  message: string | null
}
