<script setup lang="ts">
import { computed, ref } from 'vue'
import { IS_DEMO_MODE } from './api/client'
import AnalysisStatusBanner from './components/AnalysisStatusBanner.vue'
import JobInputPanel from './components/JobInputPanel.vue'
import ProfileForm from './components/ProfileForm.vue'
import ResultsSection from './components/ResultsSection.vue'
import { useAnalysisFlow } from './composables/useAnalysisFlow'
import type { MatchProfile } from './types/api'

const profile = ref<MatchProfile>({
  education: null,
  major: null,
  graduationYear: null,
  workRights: null,
})

const lastMatchedSnapshot = ref<string | null>(null)

function serializeProfile(value: MatchProfile): string {
  return JSON.stringify({
    education: value.education,
    major: value.major?.trim() || null,
    graduationYear: value.graduationYear,
    workRights: value.workRights,
  })
}

function getNormalizedProfile(): MatchProfile {
  return {
    education: profile.value.education,
    major: profile.value.major?.trim() || null,
    graduationYear: profile.value.graduationYear,
    workRights: profile.value.workRights,
  }
}

const {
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
} = useAnalysisFlow(() => {
  const normalized = getNormalizedProfile()
  lastMatchedSnapshot.value = serializeProfile(normalized)
  return normalized
})

const isBusy = computed(() => isSubmitting.value || isPolling.value)
const canMatch = computed(
  () =>
    analysis.value !== null &&
    analysis.value.status === 'COMPLETED' &&
    analysis.value.jobs.length > 0,
)
const isProfileDirty = computed(() => {
  if (!canMatch.value || lastMatchedSnapshot.value === null) {
    return false
  }
  return serializeProfile(profile.value) !== lastMatchedSnapshot.value
})

async function handleCheckEligibility() {
  if (!canMatch.value) return
  const normalized = getNormalizedProfile()
  lastMatchedSnapshot.value = serializeProfile(normalized)
  await runMatch(normalized)
}
</script>

<template>
  <div class="app-shell">
    <a href="#main-content" class="skip-link">Skip to main content</a>

    <header class="app-header">
      <div class="container header-inner">
        <div class="brand">
          <div class="brand-mark" aria-hidden="true">✓</div>
          <div>
            <div class="brand-title-row">
              <h1 class="brand-name">CanIApply</h1>
              <span
                v-if="IS_DEMO_MODE"
                class="demo-badge"
                role="status"
              >
                <span aria-hidden="true">◆</span> Demo data
              </span>
            </div>
            <p class="brand-tagline">
              Check job eligibility with verifiable evidence from the original posting.
            </p>
          </div>
        </div>
      </div>
    </header>

    <div
      v-if="IS_DEMO_MODE"
      class="demo-strip"
      role="region"
      aria-label="Demo mode notice"
    >
      <div class="container demo-strip-inner">
        <strong>Demo data active:</strong>
        Using simulated fictional jobs and responses (<code>VITE_USE_MOCK=true</code>). Start without demo mode to call the live backend at <code>/api</code>.
      </div>
    </div>

    <main id="main-content" class="container main-content" tabindex="-1">
      <div class="workspace-grid">
        <JobInputPanel
          :busy="isBusy"
          @submit-excel="submitExcel"
          @submit-text="submitText"
        />

        <ProfileForm
          v-model="profile"
          :can-match="canMatch"
          :is-matching="isMatching"
          :dirty="isProfileDirty"
          @check-eligibility="handleCheckEligibility"
        />
      </div>

      <AnalysisStatusBanner
        :analysis="analysis"
        :is-submitting="isSubmitting"
        :is-polling="isPolling"
        :elapsed-seconds="displayElapsedSeconds"
        :request-error="requestError"
        @cancel="cancelAnalysis"
      />

      <ResultsSection
        :analysis="analysis"
        :match-results="matchResults"
        :is-matching="isMatching"
        :match-error="matchError"
      />
    </main>

    <footer class="app-footer">
      <div class="container footer-inner">
        <h2 class="footer-heading">Important disclosures</h2>
        <ul class="disclosure-list">
          <li>
            <strong>For reference only:</strong> Eligibility verdicts are automated guidance. Always confirm requirements against the official job posting before applying.
          </li>
          <li>
            <strong>Nothing is saved:</strong> Your profile details, uploaded spreadsheets, and pasted text are never saved or logged.
          </li>
          <li>
            <strong>AI processing:</strong> Pasted job text and uploaded Excel files are sent to an AI model to extract structured requirements.
          </li>
        </ul>
      </div>
    </footer>
  </div>
</template>
