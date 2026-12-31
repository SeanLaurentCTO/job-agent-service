import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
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
  context?: 'submit' | 'poll' | 'match'
}

function toUiError(
  err: unknown,
  context?: 'submit' | 'poll' | 'match',
): UiError {
  if (err instanceof ApiRequestError) {
    return { code: err.code, message: err.message, context }
  }
  if (err instanceof Error) {
    return { code: 'INTERNAL_ERROR', message: err.message, context }
  }
  return {
    code: 'INTERNAL_ERROR',
    message: 'Something went wrong. Please try again.',
    context,
  }
}

function normalizeAnalysis(data: AnalysisResponse): AnalysisResponse {
  return {
    ...data,
    elapsedSeconds:
      typeof data.elapsedSeconds === 'number' &&
      Number.isFinite(data.elapsedSeconds) &&
      data.elapsedSeconds >= 0
        ? data.elapsedSeconds
        : 0,
    notices: Array.isArray(data.notices) ? data.notices : [],
    jobs: Array.isArray(data.jobs) ? data.jobs : [],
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
  const resumableAnalysisId = ref<string | null>(null)

  const canResumePoll = computed(
    () =>
      !isSubmitting.value &&
      !isPolling.value &&
      resumableAnalysisId.value !== null &&
      requestError.value?.code === 'NETWORK_ERROR',
  )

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

  async function runMatch(profile?: MatchProfile): Promise<boolean> {
    const current = analysis.value
    if (!current || current.status !== 'COMPLETED') {
      return false
    }
    if (current.jobs.length === 0) {
      matchResults.value = []
      matchError.value = null
      return true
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
      if (token !== runToken || matchController !== controller) {
        return false
      }
      matchResults.value = Array.isArray(response.results)
        ? response.results
        : []
      return true
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') {
        return false
      }
      if (token !== runToken || matchController !== controller) {
        return false
      }
      matchError.value = toUiError(err, 'match')
      return false
    } finally {
      if (token === runToken && matchController === controller) {
        isMatching.value = false
        matchController = null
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
      const raw = await apiClient.getAnalysis(analysisId, controller.signal)
      if (token !== runToken) {
        return
      }
      const data = normalizeAnalysis(raw)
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
      resumableAnalysisId.value = null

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
      if (analysis.value?.status === 'RUNNING') {
        analysis.value = null
      }
      const uiErr = toUiError(err, 'poll')
      resumableAnalysisId.value =
        uiErr.code === 'NETWORK_ERROR' ? analysisId : null
      requestError.value = uiErr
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
    resumableAnalysisId.value = null
    isSubmitting.value = true

    try {
      const created = await submitFn(controller.signal)
      if (token !== runToken) {
        return
      }
      if (!created?.id || typeof created.id !== 'string') {
        throw new ApiRequestError(
          'INTERNAL_ERROR',
          'The server did not return a valid analysis ID. Please try again.',
          500,
        )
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
      activeController = null
      stopElapsedTicker()
      requestError.value = toUiError(err, 'submit')
    }
  }

  function submitExcel(file: File) {
    return startSubmission((signal) => apiClient.submitExcel(file, signal))
  }

  function submitText(text: string) {
    return startSubmission((signal) => apiClient.submitText(text, signal))
  }

  async function resumePolling() {
    const id = resumableAnalysisId.value
    if (!id) {
      return
    }
    stopPolling()
    const token = runToken
    requestError.value = null
    isPolling.value = true
    startElapsedTicker(displayElapsedSeconds.value)
    await pollOnce(id, token)
  }

  function cancelAnalysis(options?: { clearError?: boolean }) {
    const wasActive = isSubmitting.value || isPolling.value
    if (wasActive) {
      stopPolling()
      if (analysis.value?.status === 'RUNNING') {
        analysis.value = null
      }
    }
    resumableAnalysisId.value = null
    if (options?.clearError) {
      requestError.value = null
    }
  }

  function handlePageHide() {
    stopPolling()
  }

  onMounted(() => {
    window.addEventListener('pagehide', handlePageHide)
  })

  onBeforeUnmount(() => {
    window.removeEventListener('pagehide', handlePageHide)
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
    canResumePoll,
    submitExcel,
    submitText,
    runMatch,
    resumePolling,
    cancelAnalysis,
  }
}
