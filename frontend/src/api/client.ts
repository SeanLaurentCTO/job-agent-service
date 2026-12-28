import type {
  AnalysisResponse,
  ApiErrorBody,
  CreateAnalysisResponse,
  MatchProfile,
  MatchResponse,
} from '../types/api'
import { ApiRequestError, type AnalysisApiClient } from './apiTypes'
import { mockApiClient } from './mockClient'

export { ApiRequestError } from './apiTypes'

export const IS_DEMO_MODE = import.meta.env.VITE_USE_MOCK === 'true'

async function parseError(response: Response): Promise<ApiRequestError> {
  try {
    const body = (await response.json()) as Partial<ApiErrorBody>
    if (typeof body.message === 'string' && body.message.trim().length > 0) {
      return new ApiRequestError(
        typeof body.code === 'string' ? body.code : 'INTERNAL_ERROR',
        body.message,
        response.status,
      )
    }
  } catch {
    // Response was not JSON (e.g., proxy or gateway error)
  }

  if (response.status === 413) {
    return new ApiRequestError(
      'FILE_TOO_LARGE',
      'File exceeds the 10 MB limit. Please upload a smaller spreadsheet.',
      413,
    )
  }
  if (response.status >= 500) {
    return new ApiRequestError(
      'INTERNAL_ERROR',
      'The server could not complete your request. Please make sure the backend is running and try again.',
      response.status,
    )
  }
  return new ApiRequestError(
    'INTERNAL_ERROR',
    `Request failed with status ${response.status}.`,
    response.status,
  )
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
      'Unable to reach the CanIApply backend. Check that the server is running on http://localhost:8080.',
      0,
    )
  }

  if (!response.ok) {
    throw await parseError(response)
  }

  return (await response.json()) as T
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
