<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { UiError } from '../composables/useAnalysisFlow'
import { getErrorPresentation, VERDICT_META } from '../constants/labels'
import type { AnalysisResponse, JobMatchResult, Verdict } from '../types/api'
import JobResultCard from './JobResultCard.vue'

type FilterOption = 'ALL' | Verdict

const props = defineProps<{
  analysis: AnalysisResponse | null
  matchResults: JobMatchResult[]
  isMatching: boolean
  matchError: UiError | null
}>()

const activeFilter = ref<FilterOption>('ALL')
const expandedIds = ref<Set<string>>(new Set())
const lastAutoExpandedAnalysisId = ref<string | null>(null)

const matchMap = computed(() => {
  const map = new Map<string, JobMatchResult>()
  for (const item of props.matchResults) {
    map.set(item.jobId, item)
  }
  return map
})

const matchErrorPresentation = computed(() => {
  if (!props.matchError) return null
  const base = getErrorPresentation(
    props.matchError.code,
    props.matchError.message,
  )
  switch (props.matchError.code) {
    case 'ANALYSIS_NOT_FOUND':
      return {
        ...base,
        actionHint:
          'Your profile details in Step 2 are kept. Return to Step 1 and submit your job posting again to run a new analysis.',
      }
    case 'ANALYSIS_NOT_READY':
      return {
        ...base,
        actionHint:
          'Your profile details in Step 2 are kept. Wait for the analysis to finish or submit your job posting again in Step 1.',
      }
    case 'INVALID_REQUEST':
      return {
        ...base,
        actionHint:
          'Your profile details in Step 2 are kept. Review your entered profile values and try again.',
      }
    case 'NETWORK_ERROR':
    case 'INTERNAL_ERROR':
      return {
        ...base,
        actionHint:
          'Your profile details in Step 2 are kept. Make sure the backend server is running and try checking eligibility again.',
      }
    default:
      return base
  }
})

watch(
  [() => props.analysis?.id, () => props.analysis?.status],
  ([id, status], [prevId]) => {
    if (id !== prevId) {
      activeFilter.value = 'ALL'
      expandedIds.value = new Set()
      lastAutoExpandedAnalysisId.value = null
    }
    if (
      id &&
      status === 'COMPLETED' &&
      lastAutoExpandedAnalysisId.value !== id
    ) {
      lastAutoExpandedAnalysisId.value = id
      const firstJob = props.analysis?.jobs[0]
      expandedIds.value = firstJob ? new Set([firstJob.id]) : new Set()
    }
  },
  { immediate: true },
)

const counts = computed(() => {
  const summary = {
    ALL: props.analysis?.jobs.length ?? 0,
    ELIGIBLE: 0,
    UNCLEAR: 0,
    NOT_ELIGIBLE: 0,
  }
  if (!props.analysis) return summary
  for (const job of props.analysis.jobs) {
    const verdict = matchMap.value.get(job.id)?.verdict ?? 'UNCLEAR'
    summary[verdict] += 1
  }
  return summary
})

const filteredJobs = computed(() => {
  if (!props.analysis) return []
  if (activeFilter.value === 'ALL') return props.analysis.jobs
  return props.analysis.jobs.filter((job) => {
    const verdict = matchMap.value.get(job.id)?.verdict ?? 'UNCLEAR'
    return verdict === activeFilter.value
  })
})

function toggleExpand(jobId: string) {
  const next = new Set(expandedIds.value)
  if (next.has(jobId)) {
    next.delete(jobId)
  } else {
    next.add(jobId)
  }
  expandedIds.value = next
}

function expandAll() {
  expandedIds.value = new Set(filteredJobs.value.map((j) => j.id))
}

function collapseAll() {
  expandedIds.value = new Set()
}
</script>

<template>
  <section
    v-if="props.analysis && props.analysis.status === 'COMPLETED'"
    class="results-section"
    aria-labelledby="step-results-heading"
  >
    <div class="results-header">
      <div>
        <div class="panel-header">
          <span class="step-pill">Step 3</span>
          <h2 id="step-results-heading" class="panel-title">Eligibility results</h2>
        </div>
        <p class="panel-subtitle">
          Source:
          <strong>{{ props.analysis.sourceName || (props.analysis.sourceType === 'EXCEL' ? 'Uploaded spreadsheet' : 'Pasted text') }}</strong>
          · {{ props.analysis.jobs.length }} {{ props.analysis.jobs.length === 1 ? 'job' : 'jobs' }} found
          <span v-if="props.analysis.elapsedSeconds > 0">
            · Analyzed in {{ props.analysis.elapsedSeconds }}s
          </span>
        </p>
      </div>

      <div v-if="props.analysis.jobs.length > 0" class="results-bulk-actions">
        <button type="button" class="btn btn-ghost btn-sm" @click="expandAll">
          Expand all
        </button>
        <button type="button" class="btn btn-ghost btn-sm" @click="collapseAll">
          Collapse all
        </button>
      </div>
    </div>

    <!-- Analysis Notices (always prominently visible when present) -->
    <div
      v-if="props.analysis.notices.length > 0"
      class="notices-banner"
      role="status"
      aria-label="Analysis notices"
    >
      <p class="notices-title">
        <span aria-hidden="true">⚠</span> Notices to review
      </p>
      <ul class="notices-list">
        <li v-for="(notice, idx) in props.analysis.notices" :key="idx">
          {{ notice }}
        </li>
      </ul>
    </div>

    <!-- Match API Error -->
    <div
      v-if="props.matchError && matchErrorPresentation"
      class="status-card status-error"
      role="alert"
    >
      <div class="status-text">
        <h3 class="status-title">
          <span aria-hidden="true">✕</span> {{ matchErrorPresentation.title }}
        </h3>
        <p class="status-desc">{{ matchErrorPresentation.message }}</p>
        <p class="status-action-hint">{{ matchErrorPresentation.actionHint }}</p>
        <p class="error-code-line">
          Error code: <code>{{ props.matchError.code }}</code>
        </p>
      </div>
    </div>

    <!-- Empty Result State -->
    <div
      v-if="props.analysis.jobs.length === 0"
      class="empty-state"
      role="status"
    >
      <p class="empty-icon" aria-hidden="true">○</p>
      <h3 class="empty-title">No jobs found</h3>
      <p class="empty-desc">
        CanIApply finished analyzing your submission, but did not find any job openings.
        Check that the spreadsheet contains a job table or paste the section with job titles and requirements.
      </p>
    </div>

    <!-- Results Filters & List -->
    <template v-else>
      <div
        class="filter-bar"
        role="group"
        aria-label="Filter results by eligibility verdict"
      >
        <button
          type="button"
          class="filter-pill"
          :class="{ active: activeFilter === 'ALL' }"
          :aria-pressed="activeFilter === 'ALL'"
          @click="activeFilter = 'ALL'"
        >
          All ({{ counts.ALL }})
        </button>
        <button
          type="button"
          class="filter-pill filter-eligible"
          :class="{ active: activeFilter === 'ELIGIBLE' }"
          :aria-pressed="activeFilter === 'ELIGIBLE'"
          @click="activeFilter = 'ELIGIBLE'"
        >
          <span aria-hidden="true">{{ VERDICT_META.ELIGIBLE.symbol }}</span>
          Eligible ({{ counts.ELIGIBLE }})
        </button>
        <button
          type="button"
          class="filter-pill filter-unclear"
          :class="{ active: activeFilter === 'UNCLEAR' }"
          :aria-pressed="activeFilter === 'UNCLEAR'"
          @click="activeFilter = 'UNCLEAR'"
        >
          <span aria-hidden="true">{{ VERDICT_META.UNCLEAR.symbol }}</span>
          Unclear ({{ counts.UNCLEAR }})
        </button>
        <button
          type="button"
          class="filter-pill filter-not-eligible"
          :class="{ active: activeFilter === 'NOT_ELIGIBLE' }"
          :aria-pressed="activeFilter === 'NOT_ELIGIBLE'"
          @click="activeFilter = 'NOT_ELIGIBLE'"
        >
          <span aria-hidden="true">{{ VERDICT_META.NOT_ELIGIBLE.symbol }}</span>
          Not eligible ({{ counts.NOT_ELIGIBLE }})
        </button>
      </div>

      <p v-if="props.isMatching" class="matching-indicator" role="status">
        Updating eligibility results…
      </p>

      <div v-if="filteredJobs.length === 0" class="empty-filter-state">
        No jobs match this filter. Choose <strong>All</strong> to see every extracted job.
      </div>

      <div v-else class="job-list">
        <JobResultCard
          v-for="job in filteredJobs"
          :key="job.id"
          :job="job"
          :match="matchMap.get(job.id) ?? null"
          :expanded="expandedIds.has(job.id)"
          @toggle="toggleExpand"
        />
      </div>
    </template>
  </section>
</template>
