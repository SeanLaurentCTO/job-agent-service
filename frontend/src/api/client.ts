import type {
  AnalysisResponse,
  ApiErrorBody,
  CreateAnalysisResponse,
  MatchProfile,
  MatchResponse,
} from '../types/api'
import { getErrorPresentation } from '../constants/labels'
import { ApiRequestError, type AnalysisApiClient } from './apiTypes'
import { mockApiClient } from './mockClient'

export { ApiRequestError } from './apiTypes'

export const IS_DEMO_MODE = import.meta.env.VITE_USE_MOCK === 'true'

function inferErrorCodeFromStatus(status: number): string {
  switch (status) {
    case 400:
      return 'INVALID_REQUEST'
    case 404:
      return 'ANALYSIS_NOT_FOUND'
    case 409:
      return 'ANALYSIS_NOT_READY'
    case 413:
      return 'FILE_TOO_LARGE'
    case 429:
      return 'TOO_MANY_ANALYSES'
    default:
      return 'INTERNAL_ERROR'
  }
}

async function parseError(response: Response): Promise<ApiRequestError> {
  const fallbackCode = inferErrorCodeFromStatus(response.status)

  try {
    const body = (await response.json()) as Partial<ApiErrorBody>
    const code =
      typeof body.code === 'string' && body.code.trim().length > 0
        ? body.code.trim()
        : fallbackCode
    const message =
      typeof body.message === 'string' && body.message.trim().length > 0
        ? body.message.trim()
        : getErrorPresentation(code).message
    return new ApiRequestError(code, message, response.status)
  } catch {
    // Response was not JSON (e.g., Vite proxy error when backend is stopped, or gateway error)
  }

  if (response.status >= 500) {
    return new ApiRequestError(
      'INTERNAL_ERROR',
      'Unable to reach the CanIApply backend or the server failed to respond. Make sure the backend is running on http://localhost:8080 and try again.',
      response.status,
    )
  }

  const presentation = getErrorPresentation(fallbackCode)
  return new ApiRequestError(fallbackCode, presentation.message, response.status)
}

async function requestJson<T>(
  url: string,
  init: RequestInit,
): Promise<T> {
  let response: Response
  try {
    response = await fetch(url, init)
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      throw err
    }
    throw new ApiRequestError(
      'NETWORK_ERROR',
      'Unable to reach the CanIApply backend. Check your connection and confirm the server is running on http://localhost:8080.',
      0,
    )
  }

  if (!response.ok) {
    throw await parseError(response)
  }

  try {
    return (await response.json()) as T
  } catch {
    throw new ApiRequestError(
      'INTERNAL_ERROR',
      'Received an unexpected response from the server. Make sure the backend is running on http://localhost:8080 and try again.',
      response.status,
    )
  }
}

const httpApiClient: AnalysisApiClient = {
  submitExcel(file: File, signal?: AbortSignal): Promise<CreateAnalysisResponse> {
    const formData = new FormData()
    formData.append('file', file)
    return requestJson<CreateAnalysisResponse>('/api/analyses/excel', {
      method: 'POST',
      body: formData,
      signal,
    })
  },

  submitText(text: string, signal?: AbortSignal): Promise<CreateAnalysisResponse> {
    return requestJson<CreateAnalysisResponse>('/api/analyses/text', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ text }),
      signal,
    })
  },

  getAnalysis(id: string, signal?: AbortSignal): Promise<AnalysisResponse> {
    return requestJson<AnalysisResponse>(
      `/api/analyses/${encodeURIComponent(id)}`,
      {
        method: 'GET',
        signal,
      },
    )
  },

  matchAnalysis(
    id: string,
    profile: MatchProfile,
    signal?: AbortSignal,
  ): Promise<MatchResponse> {
    return requestJson<MatchResponse>(
      `/api/analyses/${encodeURIComponent(id)}/matches`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(profile),
        signal,
      },
    )
  },
}

export const apiClient: AnalysisApiClient = IS_DEMO_MODE
  ? mockApiClient
  : httpApiClient
