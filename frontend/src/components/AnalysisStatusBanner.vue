<script setup lang="ts">
import { computed } from 'vue'
import type { UiError } from '../composables/useAnalysisFlow'
import { getErrorPresentation, STAGE_LABELS } from '../constants/labels'
import type { AnalysisResponse } from '../types/api'

const props = defineProps<{
  analysis: AnalysisResponse | null
  isSubmitting: boolean
  isPolling: boolean
  elapsedSeconds: number
  requestError: UiError | null
  canResume: boolean
}>()

const emit = defineEmits<{
  cancel: []
  resume: []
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

const failedPresentation = computed(() => {
  if (props.analysis?.status !== 'FAILED') return null
  return getErrorPresentation(
    props.analysis.error?.code,
    props.analysis.error?.message,
  )
})

const requestErrorPresentation = computed(() => {
  if (!props.requestError) return null
  const base = getErrorPresentation(
    props.requestError.code,
    props.requestError.message,
  )
  if (props.requestError.code === 'NETWORK_ERROR' && props.canResume) {
    return {
      ...base,
      actionHint:
        'Waiting has stopped and your input is still in Step 1. Once the connection is restored, click Check status again or submit again.',
    }
  }
  return base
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
          Elapsed: <strong>{{ formattedElapsed }}</strong> · Status updates automatically.
          Short text usually finishes faster; spreadsheets and larger files take longer.
        </p>
        <ul
          v-if="props.analysis && props.analysis.notices.length > 0"
          class="status-notices"
        >
          <li v-for="(notice, idx) in props.analysis.notices" :key="idx">
            {{ notice }}
          </li>
        </ul>
      </div>
    </div>
    <div class="status-actions">
      <button
        type="button"
        class="btn btn-secondary btn-sm"
        @click="emit('cancel')"
      >
        Stop waiting
      </button>
    </div>
  </section>

  <!-- Analysis Failed State (from GET /api/analyses/{id}) -->
  <section
    v-else-if="props.analysis?.status === 'FAILED' && failedPresentation"
    class="status-card status-error"
    role="alert"
  >
    <div class="status-text">
      <h2 class="status-title">
        <span aria-hidden="true">✕</span> {{ failedPresentation.title }}
      </h2>
      <p class="status-desc">{{ failedPresentation.message }}</p>
      <p class="status-action-hint">{{ failedPresentation.actionHint }}</p>
      <ul
        v-if="props.analysis.notices.length > 0"
        class="status-notices"
      >
        <li v-for="(notice, idx) in props.analysis.notices" :key="idx">
          {{ notice }}
        </li>
      </ul>
      <p v-if="props.analysis.error?.code" class="error-code-line">
        Error code: <code>{{ props.analysis.error.code }}</code>
      </p>
    </div>
  </section>

  <!-- Request / Network Error State -->
  <section
    v-else-if="props.requestError && requestErrorPresentation"
    class="status-card status-error"
    role="alert"
  >
    <div class="status-text">
      <h2 class="status-title">
        <span aria-hidden="true">✕</span> {{ requestErrorPresentation.title }}
      </h2>
      <p class="status-desc">{{ requestErrorPresentation.message }}</p>
      <p class="status-action-hint">{{ requestErrorPresentation.actionHint }}</p>
      <p class="error-code-line">
        Error code: <code>{{ props.requestError.code }}</code>
      </p>
    </div>
    <div v-if="props.canResume" class="status-actions">
      <button
        type="button"
        class="btn btn-secondary btn-sm"
        @click="emit('resume')"
      >
        Check status again
      </button>
    </div>
  </section>
</template>
