<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { EDUCATION_OPTIONS, WORK_RIGHTS_OPTIONS } from '../constants/labels'
import {
  MAX_GRADUATION_YEAR,
  MAX_MAJOR_LENGTH,
  MIN_GRADUATION_YEAR,
  type EducationLevel,
  type MatchProfile,
  type ProfileWorkRights,
} from '../types/api'

const props = defineProps<{
  modelValue: MatchProfile
  canMatch: boolean
  isMatching: boolean
  dirty: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: MatchProfile]
  checkEligibility: []
}>()

const yearInput = ref(
  props.modelValue.graduationYear !== null
    ? String(props.modelValue.graduationYear)
    : '',
)
const yearError = ref<string | null>(null)
const majorError = ref<string | null>(null)

watch(
  () => props.modelValue.graduationYear,
  (val) => {
    const next = val !== null ? String(val) : ''
    if (next !== yearInput.value && yearError.value === null) {
      yearInput.value = next
    }
  },
)

const hasAnyValue = computed(
  () =>
    props.modelValue.education !== null ||
    (props.modelValue.major !== null && props.modelValue.major.trim().length > 0) ||
    yearInput.value.trim().length > 0 ||
    props.modelValue.workRights !== null,
)

function updateEducation(event: Event) {
  const val = (event.target as HTMLSelectElement).value
  emit('update:modelValue', {
    ...props.modelValue,
    education: val === '' ? null : (val as EducationLevel),
  })
}

function updateMajor(event: Event) {
  const raw = (event.target as HTMLInputElement).value
  if (raw.length > MAX_MAJOR_LENGTH) {
    majorError.value = `Major must be ${MAX_MAJOR_LENGTH} characters or fewer.`
  } else {
    majorError.value = null
  }
  emit('update:modelValue', {
    ...props.modelValue,
    major: raw.trim().length === 0 ? null : raw,
  })
}

function updateGraduationYear(event: Event) {
  const raw = (event.target as HTMLInputElement).value.trim()
  yearInput.value = raw
  if (raw === '') {
    yearError.value = null
    emit('update:modelValue', {
      ...props.modelValue,
      graduationYear: null,
    })
    return
  }
  if (!/^\d{4}$/.test(raw)) {
    yearError.value = `Enter a 4-digit year between ${MIN_GRADUATION_YEAR} and ${MAX_GRADUATION_YEAR}.`
    return
  }
  const num = Number(raw)
  if (num < MIN_GRADUATION_YEAR || num > MAX_GRADUATION_YEAR) {
    yearError.value = `Graduation year must be between ${MIN_GRADUATION_YEAR} and ${MAX_GRADUATION_YEAR}.`
    return
  }
  yearError.value = null
  emit('update:modelValue', {
    ...props.modelValue,
    graduationYear: num,
  })
}

function updateWorkRights(event: Event) {
  const val = (event.target as HTMLSelectElement).value
  emit('update:modelValue', {
    ...props.modelValue,
    workRights: val === '' ? null : (val as ProfileWorkRights),
  })
}

function handleSubmit() {
  if (yearError.value || majorError.value) {
    return
  }
  emit('checkEligibility')
}

function clearProfile() {
  yearInput.value = ''
  yearError.value = null
  majorError.value = null
  emit('update:modelValue', {
    education: null,
    major: null,
    graduationYear: null,
    workRights: null,
  })
}
</script>

<template>
  <section class="panel" aria-labelledby="step-profile-heading">
    <div class="panel-header">
      <span class="step-pill">Step 2</span>
      <h2 id="step-profile-heading" class="panel-title">Your background</h2>
    </div>
    <p class="panel-subtitle">
      All fields are optional. Your profile is used only to calculate results—it is not stored and is not sent to the AI model. Blank fields are shown as
      <strong>Unclear</strong> rather than guessed.
    </p>

    <form class="profile-form" novalidate @submit.prevent="handleSubmit">
      <div class="form-field">
        <label for="profile-education" class="field-label">
          Highest education
        </label>
        <select
          id="profile-education"
          class="select-input"
          :value="props.modelValue.education ?? ''"
          @change="updateEducation"
        >
          <option value="">Not specified</option>
          <option
            v-for="opt in EDUCATION_OPTIONS"
            :key="opt.value"
            :value="opt.value"
          >
            {{ opt.label }}
          </option>
        </select>
      </div>

      <div class="form-field">
        <label for="profile-major" class="field-label">
          Major / Field of study
        </label>
        <input
          id="profile-major"
          type="text"
          class="text-input"
          :class="{ 'input-error': !!majorError }"
          :value="props.modelValue.major ?? ''"
          :maxlength="MAX_MAJOR_LENGTH + 10"
          placeholder="e.g. Computer Science"
          aria-describedby="profile-major-hint"
          @input="updateMajor"
        />
        <p id="profile-major-hint" class="field-hint">
          Up to {{ MAX_MAJOR_LENGTH }} characters. Exact matches pass; different names are marked Unclear for manual review.
        </p>
        <p v-if="majorError" class="field-error" role="alert">
          <span aria-hidden="true">⚠</span> {{ majorError }}
        </p>
      </div>

      <div class="form-field">
        <label for="profile-grad-year" class="field-label">
          Graduation year
        </label>
        <input
          id="profile-grad-year"
          type="text"
          inputmode="numeric"
          class="text-input"
          :class="{ 'input-error': !!yearError }"
          :value="yearInput"
          placeholder="e.g. 2027"
          aria-describedby="profile-year-hint"
          @input="updateGraduationYear"
        />
        <p id="profile-year-hint" class="field-hint">
          4-digit year ({{ MIN_GRADUATION_YEAR }}–{{ MAX_GRADUATION_YEAR }}).
        </p>
        <p v-if="yearError" class="field-error" role="alert">
          <span aria-hidden="true">⚠</span> {{ yearError }}
        </p>
      </div>

      <div class="form-field">
        <label for="profile-work-rights" class="field-label">
          Work rights (based on the job's country)
        </label>
        <select
          id="profile-work-rights"
          class="select-input"
          :value="props.modelValue.workRights ?? ''"
          aria-describedby="profile-work-rights-hint"
          @change="updateWorkRights"
        >
          <option value="">Not specified</option>
          <option
            v-for="opt in WORK_RIGHTS_OPTIONS"
            :key="opt.value"
            :value="opt.value"
          >
            {{ opt.label }}
          </option>
        </select>
        <p id="profile-work-rights-hint" class="field-hint">
          Choose your legal right to work in the country where the job is located.
        </p>
      </div>

      <div class="panel-actions">
        <button
          type="submit"
          class="btn btn-primary"
          :disabled="!props.canMatch || props.isMatching || !!yearError || !!majorError"
        >
          {{
            props.isMatching
              ? 'Checking eligibility…'
              : props.dirty && props.canMatch
                ? 'Update eligibility results'
                : 'Check eligibility'
          }}
        </button>
        <button
          v-if="hasAnyValue"
          type="button"
          class="btn btn-ghost"
          @click="clearProfile"
        >
          Clear
        </button>
      </div>

      <p v-if="!props.canMatch" class="field-hint">
        Analyze a spreadsheet or job text in Step 1 first; you can re-check anytime without re-running the AI.
      </p>
      <p v-else-if="props.dirty" class="dirty-hint" role="status">
        <span aria-hidden="true">●</span> Profile updated — click <strong>Update eligibility results</strong> to re-check.
      </p>
    </form>
  </section>
</template>
