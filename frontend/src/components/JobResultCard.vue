<script setup lang="ts">
import { computed } from 'vue'
import {
  CHECK_RESULT_META,
  CONDITION_TYPE_LABELS,
  getMissingInfoGuidance,
  VERDICT_META,
} from '../constants/labels'
import type { AnalyzedJob, JobMatchResult } from '../types/api'

const props = defineProps<{
  job: AnalyzedJob
  match: JobMatchResult | null
  expanded: boolean
}>()

const emit = defineEmits<{
  toggle: [jobId: string]
}>()

const verdictMeta = computed(() =>
  props.match ? VERDICT_META[props.match.verdict] : VERDICT_META.UNCLEAR,
)

const panelId = computed(() => `job-details-${props.job.id}`)

const locationMeta = computed(() => {
  const parts: string[] = []
  if (props.job.employer) parts.push(props.job.employer)
  if (props.job.location) parts.push(props.job.location)
  return parts.join(' · ')
})
</script>

<template>
  <article
    class="job-card"
    :class="`tone-${verdictMeta.tone}`"
    :aria-labelledby="`job-title-${props.job.id}`"
  >
    <div class="job-card-top">
      <div class="job-card-heading">
        <div class="badge-row">
          <span class="verdict-badge" :class="`verdict-${verdictMeta.tone}`">
            <span class="badge-symbol" aria-hidden="true">{{ verdictMeta.symbol }}</span>
            <span>{{ verdictMeta.label }}</span>
          </span>

          <span v-if="!props.job.complete" class="warning-badge">
            <span aria-hidden="true">⚠</span>
            <span>Incomplete extraction</span>
          </span>

          <span
            v-if="props.job.sheetName !== null && props.job.rowNo !== null"
            class="source-badge"
          >
            Sheet: {{ props.job.sheetName }} · Row {{ props.job.rowNo }}
          </span>
          <span v-else class="source-badge">
            Pasted text
          </span>
        </div>

        <h3 :id="`job-title-${props.job.id}`" class="job-title">
          {{ props.job.title }}
        </h3>
        <p v-if="locationMeta" class="job-meta">
          {{ locationMeta }}
        </p>
      </div>

      <button
        type="button"
        class="btn btn-secondary btn-sm expand-btn"
        :aria-expanded="props.expanded"
        :aria-controls="panelId"
        @click="emit('toggle', props.job.id)"
      >
        <span>{{ props.expanded ? 'Hide details' : 'View reasons & text' }}</span>
        <span aria-hidden="true">{{ props.expanded ? '▲' : '▼' }}</span>
      </button>
    </div>

    <p v-if="props.match?.summary" class="job-summary">
      {{ props.match.summary }}
    </p>

    <div v-if="props.expanded" :id="panelId" class="job-details">
      <div v-if="!props.job.complete" class="incomplete-callout" role="note">
        <strong><span aria-hidden="true">⚠</span> Requirements may be incomplete:</strong>
        Some clauses for this job could not be fully extracted or verified. CanIApply will not mark this role as Eligible—review the original posting carefully.
      </div>

      <h4 class="details-heading">Requirement checks &amp; original excerpts</h4>

      <ul v-if="props.match && props.match.checks.length > 0" class="checks-list">
        <li
          v-for="check in props.match.checks"
          :key="`${props.job.id}-${check.type}`"
          class="check-item"
        >
          <div class="check-row-top">
            <span class="check-type">
              {{ CONDITION_TYPE_LABELS[check.type] || check.type }}
            </span>
            <span
              class="check-badge"
              :class="`check-${CHECK_RESULT_META[check.result].tone}`"
            >
              <span aria-hidden="true">{{ CHECK_RESULT_META[check.result].symbol }}</span>
              <span>{{ CHECK_RESULT_META[check.result].label }}</span>
            </span>
          </div>

          <p class="check-reason">{{ check.reason }}</p>

          <div
            v-if="check.result === 'UNCLEAR' && check.missingInfo"
            class="missing-info-box"
          >
            <span class="missing-info-tag">
              {{ getMissingInfoGuidance(check.missingInfo, check.type).badge }}
            </span>
            <span class="missing-info-text">
              {{ getMissingInfoGuidance(check.missingInfo, check.type).guidance }}
            </span>
          </div>

          <div v-if="check.evidence.length > 0" class="evidence-list">
            <span class="evidence-label">Original text:</span>
            <blockquote
              v-for="(excerpt, index) in check.evidence"
              :key="index"
              class="evidence-quote"
            >
              “{{ excerpt }}”
            </blockquote>
          </div>
        </li>
      </ul>

      <details v-if="props.job.sourceText" class="source-text-details">
        <summary class="source-text-summary">
          View full original requirement text
        </summary>
        <p class="source-text-body">{{ props.job.sourceText }}</p>
      </details>
    </div>
  </article>
</template>
