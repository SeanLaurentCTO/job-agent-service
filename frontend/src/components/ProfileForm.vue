<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { EDUCATION_OPTIONS, WORK_RIGHTS_OPTIONS } from '../constants/labels'
import {
  MAX_AGE,
  MAX_EXPERIENCE_YEARS,
  MAX_GRADUATION_YEAR,
  MAX_MAJOR_LENGTH,
  MIN_AGE,
  MIN_EXPERIENCE_YEARS,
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
  showAge: boolean
  showExperience: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: MatchProfile]
  checkEligibility: []
}>()

const majorInput = ref(props.modelValue.major ?? '')
const yearInput = ref(
  props.modelValue.graduationYear !== null
    ? String(props.modelValue.graduationYear)
    : '',
)
const ageInput = ref(
  props.modelValue.age !== null ? String(props.modelValue.age) : '',
)
const experienceInput = ref(
  props.modelValue.experienceYears !== null
    ? String(props.modelValue.experienceYears)
    : '',
)

const yearError = ref<string | null>(null)
const majorError = ref<string | null>(null)
const ageError = ref<string | null>(null)
const experienceError = ref<string | null>(null)

watch(
  () => props.modelValue.major,
  (val) => {
    const next = val ?? ''
    if (
      next !== majorInput.value &&
      next !== majorInput.value.trim() &&
      majorError.value === null
    ) {
      majorInput.value = next
    }
  },
)

watch(
  () => props.modelValue.graduationYear,
  (val) => {
    const next = val !== null ? String(val) : ''
    if (
      next !== yearInput.value &&
      next !== yearInput.value.trim() &&
      yearError.value === null
    ) {
      yearInput.value = next
    }
  },
)

watch(
  () => props.modelValue.age,
  (val) => {
    const next = val !== null ? String(val) : ''
    if (
      next !== ageInput.value &&
      next !== ageInput.value.trim() &&
      ageError.value === null
    ) {
      ageInput.value = next
    }
  },
)

watch(
  () => props.modelValue.experienceYears,
  (val) => {
    const next = val !== null ? String(val) : ''
    if (
      next !== experienceInput.value &&
      next !== experienceInput.value.trim() &&
      experienceError.value === null
    ) {
      experienceInput.value = next
    }
  },
)

const hasExtraFields = computed(() => props.showAge || props.showExperience)

const extraFieldsNotice = computed(() => {
  if (props.showAge && props.showExperience) {
    return 'These postings also require age and relevant work experience. Fill in the additional fields below to check eligibility.'
  }
  if (props.showAge) {
    return 'At least one posting requires an age check. Fill in your age below to check this requirement.'
  }
  if (props.showExperience) {
    return 'At least one posting requires relevant work experience. Fill in your completed full years below to check this requirement.'
  }
  return ''
})

const effectiveAgeError = computed(() =>
  props.showAge ? ageError.value : null,
)
const effectiveExperienceError = computed(() =>
  props.showExperience ? experienceError.value : null,
)

const hasValidationError = computed(
  () =>
    !!yearError.value ||
    !!majorError.value ||
    !!effectiveAgeError.value ||
    !!effectiveExperienceError.value,
)

const hasAnyValue = computed(
  () =>
    props.modelValue.education !== null ||
    majorInput.value.trim().length > 0 ||
    (props.modelValue.major !== null &&
      props.modelValue.major.trim().length > 0) ||
    yearInput.value.trim().length > 0 ||
    props.modelValue.workRights !== null ||
    (props.showAge &&
      (ageInput.value.trim().length > 0 || props.modelValue.age !== null)) ||
    (props.showExperience &&
      (experienceInput.value.trim().length > 0 ||
        props.modelValue.experienceYears !== null)),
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
  majorInput.value = raw
  if (raw.length > MAX_MAJOR_LENGTH) {
    majorError.value = `Major must be ${MAX_MAJOR_LENGTH} characters or fewer.`
    if (props.modelValue.major !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        major: null,
      })
    }
    return
  }
  majorError.value = null
  emit('update:modelValue', {
    ...props.modelValue,
    major: raw.trim().length === 0 ? null : raw,
  })
}

function updateGraduationYear(event: Event) {
  const raw = (event.target as HTMLInputElement).value
  const trimmed = raw.trim()
  yearInput.value = raw
  if (trimmed === '') {
    yearError.value = null
    emit('update:modelValue', {
      ...props.modelValue,
      graduationYear: null,
    })
    return
  }
  if (!/^\d{4}$/.test(trimmed)) {
    yearError.value = `Enter a 4-digit year between ${MIN_GRADUATION_YEAR} and ${MAX_GRADUATION_YEAR}.`
    if (props.modelValue.graduationYear !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        graduationYear: null,
      })
    }
    return
  }
  const num = Number(trimmed)
  if (num < MIN_GRADUATION_YEAR || num > MAX_GRADUATION_YEAR) {
    yearError.value = `Graduation year must be between ${MIN_GRADUATION_YEAR} and ${MAX_GRADUATION_YEAR}.`
    if (props.modelValue.graduationYear !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        graduationYear: null,
      })
    }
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

function updateAge(event: Event) {
  const raw = (event.target as HTMLInputElement).value
  const trimmed = raw.trim()
  ageInput.value = raw
  if (trimmed === '') {
    ageError.value = null
    emit('update:modelValue', {
      ...props.modelValue,
      age: null,
    })
    return
  }
  if (!/^\d+$/.test(trimmed)) {
    ageError.value = `Enter a whole number between ${MIN_AGE} and ${MAX_AGE}.`
    if (props.modelValue.age !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        age: null,
      })
    }
    return
  }
  const num = Number(trimmed)
  if (!Number.isSafeInteger(num) || num < MIN_AGE || num > MAX_AGE) {
    ageError.value = `Age must be a whole number between ${MIN_AGE} and ${MAX_AGE}.`
    if (props.modelValue.age !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        age: null,
      })
    }
    return
  }
  ageError.value = null
  emit('update:modelValue', {
    ...props.modelValue,
    age: num,
  })
}

function updateExperienceYears(event: Event) {
  const raw = (event.target as HTMLInputElement).value
  const trimmed = raw.trim()
  experienceInput.value = raw
  if (trimmed === '') {
    experienceError.value = null
    emit('update:modelValue', {
      ...props.modelValue,
      experienceYears: null,
    })
    return
  }
  if (!/^\d+$/.test(trimmed)) {
    experienceError.value = `Enter a whole number between ${MIN_EXPERIENCE_YEARS} and ${MAX_EXPERIENCE_YEARS}.`
    if (props.modelValue.experienceYears !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        experienceYears: null,
      })
    }
    return
  }
  const num = Number(trimmed)
  if (
    !Number.isSafeInteger(num) ||
    num < MIN_EXPERIENCE_YEARS ||
    num > MAX_EXPERIENCE_YEARS
  ) {
    experienceError.value = `Work experience must be a whole number between ${MIN_EXPERIENCE_YEARS} and ${MAX_EXPERIENCE_YEARS}.`
    if (props.modelValue.experienceYears !== null) {
      emit('update:modelValue', {
        ...props.modelValue,
        experienceYears: null,
      })
    }
    return
  }
  experienceError.value = null
  emit('update:modelValue', {
    ...props.modelValue,
    experienceYears: num,
  })
}

function handleSubmit() {
  if (hasValidationError.value) {
    return
  }
  emit('checkEligibility')
}

function clearProfile() {
  majorInput.value = ''
  yearInput.value = ''
  ageInput.value = ''
  experienceInput.value = ''
  yearError.value = null
  majorError.value = null
  ageError.value = null
  experienceError.value = null
  emit('update:modelValue', {
    education: null,
    major: null,
    graduationYear: null,
    workRights: null,
    age: null,
    experienceYears: null,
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
          :value="majorInput"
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

      <!-- Always-mounted polite live region announces job-specific fields to screen readers without stealing focus -->
      <span
        class="sr-only-input"
        role="status"
        aria-live="polite"
        aria-atomic="true"
      >
        {{ extraFieldsNotice }}
      </span>

      <div v-if="hasExtraFields" class="extra-profile-section">
        <p class="extra-fields-notice">
          <span aria-hidden="true">ℹ</span> {{ extraFieldsNotice }}
        </p>

        <div v-if="props.showAge" class="form-field">
          <label for="profile-age" class="field-label">
            Age
          </label>
          <input
            id="profile-age"
            type="text"
            inputmode="numeric"
            class="text-input"
            :class="{ 'input-error': !!effectiveAgeError }"
            :value="ageInput"
            placeholder="e.g. 24"
            aria-describedby="profile-age-hint"
            @input="updateAge"
          />
          <p id="profile-age-hint" class="field-hint">
            Completed age in whole years ({{ MIN_AGE }}–{{ MAX_AGE }}). Leave blank if you prefer not to check age.
          </p>
          <p v-if="effectiveAgeError" class="field-error" role="alert">
            <span aria-hidden="true">⚠</span> {{ effectiveAgeError }}
          </p>
        </div>

        <div v-if="props.showExperience" class="form-field">
          <label for="profile-experience" class="field-label">
            Relevant work experience (years)
          </label>
          <input
            id="profile-experience"
            type="text"
            inputmode="numeric"
            class="text-input"
            :class="{ 'input-error': !!effectiveExperienceError }"
            :value="experienceInput"
            placeholder="e.g. 0 or 2"
            aria-describedby="profile-experience-hint"
            @input="updateExperienceYears"
          />
          <p id="profile-experience-hint" class="field-hint">
            Completed full years of experience relevant to the target role ({{ MIN_EXPERIENCE_YEARS }}–{{ MAX_EXPERIENCE_YEARS }}). Enter <strong>0</strong> if you have under one full year (0 is a valid value).
          </p>
          <p v-if="effectiveExperienceError" class="field-error" role="alert">
            <span aria-hidden="true">⚠</span> {{ effectiveExperienceError }}
          </p>
        </div>
      </div>

      <div class="panel-actions">
        <button
          type="submit"
          class="btn btn-primary"
          :disabled="!props.canMatch || props.isMatching || hasValidationError"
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
      <p v-else-if="props.dirty && !hasValidationError" class="dirty-hint" role="status">
        <span aria-hidden="true">●</span> Profile updated — click <strong>Update eligibility results</strong> to re-check.
      </p>
    </form>
  </section>
</template>
