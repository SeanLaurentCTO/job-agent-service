import type {
  AnalysisResponse,
  CreateAnalysisResponse,
  MatchProfile,
  MatchResponse,
} from '../types/api'

export class ApiRequestError extends Error {
  readonly code: string
  readonly status: number

  constructor(code: string, message: string, status: number) {
    super(message)
    this.name = 'ApiRequestError'
    this.code = code
    this.status = status
  }
}

export interface AnalysisApiClient {
  submitExcel(file: File, signal?: AbortSignal): Promise<CreateAnalysisResponse>
  submitText(text: string, signal?: AbortSignal): Promise<CreateAnalysisResponse>
  getAnalysis(id: string, signal?: AbortSignal): Promise<AnalysisResponse>
  matchAnalysis(
    id: string,
    profile: MatchProfile,
    signal?: AbortSignal,
  ): Promise<MatchResponse>
}
