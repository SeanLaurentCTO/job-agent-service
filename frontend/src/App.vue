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
  age: null,
  experienceYears: null,
})

const lastMatchedSnapshot = ref<string | null>(null)

function serializeProfile(
  value: MatchProfile,
  includeAge: boolean,
  includeExperience: boolean,
): string {
  return JSON.stringify({
    education: value.education,
    major: value.major?.trim() || null,
    graduationYear: value.graduationYear,
    workRights: value.workRights,
    age: includeAge ? value.age : null,
    experienceYears: includeExperience ? value.experienceYears : null,
  })
}

function getNormalizedProfile(
  includeAge: boolean,
  includeExperience: boolean,
): MatchProfile {
  return {
    education: profile.value.education,
    major: profile.value.major?.trim() || null,
    graduationYear: profile.value.graduationYear,
    workRights: profile.value.workRights,
    age: includeAge ? profile.value.age : null,
    experienceYears: includeExperience ? profile.value.experienceYears : null,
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
  canResumePoll,
  submitExcel,
  submitText,
  runMatch,
  resumePolling,
  cancelAnalysis,
} = useAnalysisFlow(() => {
  const normalized = getNormalizedProfile(showAge.value, showExperience.value)
  lastMatchedSnapshot.value = serializeProfile(
    normalized,
    showAge.value,
    showExperience.value,
  )
  return normalized
})

const isBusy = computed(() => isSubmitting.value || isPolling.value)
const canMatch = computed(
  () =>
    analysis.value !== null &&
    analysis.value.status === 'COMPLETED' &&
    analysis.value.jobs.length > 0,
)
const showAge = computed(
  () =>
    analysis.value !== null &&
    analysis.value.status === 'COMPLETED' &&
    analysis.value.jobs.some((job) =>
      job.conditions.some((c) => c.type === 'MAX_AGE' && c.required),
    ),
)
const showExperience = computed(
  () =>
    analysis.value !== null &&
    analysis.value.status === 'COMPLETED' &&
    analysis.value.jobs.some((job) =>
      job.conditions.some((c) => c.type === 'EXPERIENCE' && c.required),
    ),
)
const isProfileDirty = computed(() => {
  if (!canMatch.value || lastMatchedSnapshot.value === null) {
    return false
  }
  return (
    serializeProfile(profile.value, showAge.value, showExperience.value) !==
    lastMatchedSnapshot.value
  )
})

async function handleCheckEligibility() {
  if (!canMatch.value) return
  const normalized = getNormalizedProfile(showAge.value, showExperience.value)
  const ok = await runMatch(normalized)
  if (ok) {
    lastMatchedSnapshot.value = serializeProfile(
      normalized,
      showAge.value,
      showExperience.value,
    )
  }
}

function handleInputModeChange() {
  cancelAnalysis({ clearError: true })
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
          @mode-change="handleInputModeChange"
        />

        <ProfileForm
          v-model="profile"
          :can-match="canMatch"
          :is-matching="isMatching"
          :dirty="isProfileDirty"
          :show-age="showAge"
          :show-experience="showExperience"
          @check-eligibility="handleCheckEligibility"
        />
      </div>

      <AnalysisStatusBanner
        :analysis="analysis"
        :is-submitting="isSubmitting"
        :is-polling="isPolling"
        :elapsed-seconds="displayElapsedSeconds"
        :request-error="requestError"
        :can-resume="canResumePoll"
        @cancel="cancelAnalysis()"
        @resume="resumePolling"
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
            <strong>AI processing (Alibaba Cloud Qwen):</strong> Pasted job text and spreadsheet content are sent to Alibaba Cloud's Qwen AI model to extract requirements. Do not paste sensitive personal information.
          </li>
          <li>
            <strong>Temporary memory only:</strong> Analysis results stay temporarily in backend memory (up to about 1 hour after completion, or cleared when the server restarts) and are not written to a database.
          </li>
          <li>
            <strong>Your profile:</strong> Profile details are used only to calculate eligibility results; they are not stored and are not sent to the AI model.
          </li>
        </ul>
      </div>
    </footer>
  </div>
</template>
