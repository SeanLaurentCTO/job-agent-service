import { onBeforeUnmount, ref } from 'vue'
import { ApiRequestError, apiClient } from '../api/client'
import {
  POLL_INTERVAL_MS,
  type AnalysisResponse,
  type JobMatchResult,
  type MatchProfile,
} from '../types/api'

export interface UiError {
  code: string
  message: string
}

function toUiError(err: unknown): UiError {
  if (err instanceof ApiRequestError) {
    return { code: err.code, message: err.message }
  }
  if (err instanceof Error) {
    return { code: 'INTERNAL_ERROR', message: err.message }
  }
  return {
    code: 'INTERNAL_ERROR',
    message: 'Something went wrong. Please try again.',
  }
}

export function useAnalysisFlow(getProfile: () => MatchProfile) {
  const analysis = ref<AnalysisResponse | null>(null)
  const matchResults = ref<JobMatchResult[]>([])
  const isSubmitting = ref(false)
  const isPolling = ref(false)
  const isMatching = ref(false)
  const displayElapsedSeconds = ref(0)
  const requestError = ref<UiError | null>(null)
  const matchError = ref<UiError | null>(null)

  let pollTimerId: number | null = null
  let elapsedTickerId: number | null = null
  let activeController: AbortController | null = null
  let matchController: AbortController | null = null
  let runToken = 0

  function stopElapsedTicker() {
    if (elapsedTickerId !== null) {
      window.clearInterval(elapsedTickerId)
      elapsedTickerId = null
    }
  }

  function startElapsedTicker(initialSeconds: number) {
    stopElapsedTicker()
    displayElapsedSeconds.value = initialSeconds
    elapsedTickerId = window.setInterval(() => {
      displayElapsedSeconds.value += 1
    }, 1000)
  }

  function stopPolling() {
    runToken += 1
    if (pollTimerId !== null) {
      window.clearTimeout(pollTimerId)
      pollTimerId = null
    }
    stopElapsedTicker()
    if (activeController) {
      activeController.abort()
      activeController = null
    }
    if (matchController) {
      matchController.abort()
      matchController = null
    }
    isPolling.value = false
    isSubmitting.value = false
    isMatching.value = false
  }

  async function runMatch(profile?: MatchProfile): Promise<void> {
    const current = analysis.value
    if (!current || current.status !== 'COMPLETED') {
      return
    }
    if (current.jobs.length === 0) {
      matchResults.value = []
      matchError.value = null
      return
    }

    if (matchController) {
      matchController.abort()
    }
    const controller = new AbortController()
    matchController = controller
    const token = runToken

    isMatching.value = true
    matchError.value = null

    try {
      const response = await apiClient.matchAnalysis(
        current.id,
        profile ?? getProfile(),
        controller.signal,
      )
      if (token !== runToken) {
        return
      }
      matchResults.value = response.results
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return
      }
      if (token !== runToken) {
        return
      }
      matchError.value = toUiError(err)
    } finally {
      if (token === runToken) {
        isMatching.value = false
        if (matchController === controller) {
          matchController = null
        }
      }
    }
  }

  async function pollOnce(analysisId: string, token: number) {
    if (token !== runToken) {
      return
    }
    const controller = new AbortController()
    activeController = controller

    try {
      const data = await apiClient.getAnalysis(analysisId, controller.signal)
      if (token !== runToken) {
        return
      }
      analysis.value = data
      displayElapsedSeconds.value = Math.max(
        displayElapsedSeconds.value,
        data.elapsedSeconds,
      )

      if (data.status === 'RUNNING') {
        pollTimerId = window.setTimeout(() => {
          void pollOnce(analysisId, token)
        }, POLL_INTERVAL_MS)
        return
      }

      // COMPLETED or FAILED: stop polling cleanly
      stopElapsedTicker()
      isPolling.value = false
      activeController = null

      if (data.status === 'COMPLETED') {
        await runMatch(getProfile())
      }
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return
      }
      if (token !== runToken) {
        return
      }
      stopElapsedTicker()
      isPolling.value = false
      activeController = null
      requestError.value = toUiError(err)
    }
  }

  async function startSubmission(
    submitFn: (signal: AbortSignal) => Promise<{ id: string }>,
  ) {
    stopPolling()
    const token = runToken
    const controller = new AbortController()
    activeController = controller

    analysis.value = null
    matchResults.value = []
    requestError.value = null
    matchError.value = null
    isSubmitting.value = true

    try {
      const created = await submitFn(controller.signal)
      if (token !== runToken) {
        return
      }
      isSubmitting.value = false
      isPolling.value = true
      startElapsedTicker(0)
      await pollOnce(created.id, token)
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return
      }
      if (token !== runToken) {
        return
      }
      isSubmitting.value = false
      isPolling.value = false
      stopElapsedTicker()
      requestError.value = toUiError(err)
    }
  }

  function submitExcel(file: File) {
    return startSubmission((signal) => apiClient.submitExcel(file, signal))
  }

  function submitText(text: string) {
    return startSubmission((signal) => apiClient.submitText(text, signal))
  }

  function cancelAnalysis() {
    stopPolling()
  }

  onBeforeUnmount(() => {
    stopPolling()
  })

  return {
    analysis,
    matchResults,
    isSubmitting,
    isPolling,
    isMatching,
    displayElapsedSeconds,
    requestError,
    matchError,
    submitExcel,
    submitText,
    runMatch,
    cancelAnalysis,
  }
}
