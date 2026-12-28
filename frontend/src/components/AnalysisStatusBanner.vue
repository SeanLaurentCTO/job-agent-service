<script setup lang="ts">
import { computed } from 'vue'
import type { UiError } from '../composables/useAnalysisFlow'
import { STAGE_LABELS } from '../constants/labels'
import type { AnalysisResponse } from '../types/api'

const props = defineProps<{
  analysis: AnalysisResponse | null
  isSubmitting: boolean
  isPolling: boolean
  elapsedSeconds: number
  requestError: UiError | null
}>()

const emit = defineEmits<{
  cancel: []
}>()

const formattedElapsed = computed(() => {
  const total = Math.max(0, Math.floor(props.elapsedSeconds))
  const mins = Math.floor(total / 60)
  const secs = total % 60
  if (mins === 0) return `${secs}s`
  return `${mins}m ${String(secs).padStart(2, '0')}s`
})

const stageLabel = computed(() => {
  if (props.isSubmitting) {
    return 'Submitting your job posting…'
  }
  const stage = props.analysis?.stage
  if (stage && stage in STAGE_LABELS) {
    return STAGE_LABELS[stage]
  }
  return 'Analyzing job requirements…'
})
</script>

<template>
  <!-- Running / Polling State -->
  <section
    v-if="props.isSubmitting || props.isPolling"
    class="status-card status-running"
    role="status"
    aria-live="polite"
  >
    <div class="status-running-main">
      <span class="spinner" aria-hidden="true" />
      <div class="status-text">
        <h2 class="status-title">{{ stageLabel }}</h2>
        <p class="status-desc">
          Elapsed: <strong>{{ formattedElapsed }}</strong> · Checking status every 2 seconds.
          Larger spreadsheets can take 30 seconds to a few minutes.
        </p>
      </div>
    </div>
    <button
      type="button"
      class="btn btn-secondary btn-sm"
      @click="emit('cancel')"
    >
      Stop waiting
    </button>
  </section>

  <!-- Analysis Failed State (from GET /api/analyses/{id}) -->
  <section
    v-else-if="props.analysis?.status === 'FAILED'"
    class="status-card status-error"
    role="alert"
  >
    <div class="status-text">
      <h2 class="status-title">
        <span aria-hidden="true">✕</span> Analysis failed
      </h2>
      <p class="status-desc">
        {{
          props.analysis.error?.message ||
          'We could not finish analyzing this submission. Please check your input and try again.'
        }}
      </p>
      <p v-if="props.analysis.error?.code" class="error-code-line">
        Error code: <code>{{ props.analysis.error.code }}</code>
      </p>
    </div>
  </section>

  <!-- Request / Network Error State -->
  <section
    v-else-if="props.requestError"
    class="status-card status-error"
    role="alert"
  >
    <div class="status-text">
      <h2 class="status-title">
        <span aria-hidden="true">✕</span> Could not complete request
      </h2>
      <p class="status-desc">{{ props.requestError.message }}</p>
      <p class="error-code-line">
        Error code: <code>{{ props.requestError.code }}</code>
      </p>
    </div>
  </section>
</template>
