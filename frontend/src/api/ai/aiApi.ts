import { request } from '@/utils/http'
import type { AiDraft, AiParseRequest, AiParseResult } from './aiTypes'

export const parseText = (data: AiParseRequest) =>
  request.post<AiParseResult>('/api/ai/parse', data)

export const confirmDraft = (data: AiDraft) =>
  request.post<number>('/api/ai/confirm', data)
