import type {
  AnalysisStage,
  CheckResultStatus,
  ConditionType,
  EducationLevel,
  MissingInfoSource,
  ProfileWorkRights,
  Verdict,
} from '../types/api'

export interface SelectOption<T extends string> {
  value: T
  label: string
  hint?: string
}

export const EDUCATION_OPTIONS: SelectOption<EducationLevel>[] = [
  { value: 'ASSOCIATE', label: 'Associate degree / Diploma' },
  { value: 'BACHELOR', label: "Bachelor's degree" },
  { value: 'MASTER', label: "Master's degree" },
  { value: 'DOCTOR', label: 'Doctorate (PhD)' },
]

export const WORK_RIGHTS_OPTIONS: SelectOption<ProfileWorkRights>[] = [
  {
    value: 'CITIZEN',
    label: "Citizen of the job's country",
  },
  {
    value: 'PERMANENT_RESIDENT',
    label: "Permanent resident of the job's country",
  },
  {
    value: 'FULL_WORK_RIGHTS',
    label: "Full work rights — unrestricted visa in the job's country",
  },
  {
    value: 'LIMITED_WORK_RIGHTS',
    label: "Limited work rights — hour or duration limits in the job's country",
  },
  {
    value: 'NEEDS_SPONSORSHIP',
    label: "Needs visa sponsorship in the job's country",
  },
]

export const CONDITION_TYPE_LABELS: Record<ConditionType, string> = {
  EDUCATION: 'Education',
  MAJOR: 'Major / Field of study',
  GRADUATION_YEAR: 'Graduation year',
  WORK_RIGHTS: 'Work rights',
  EXPERIENCE: 'Work experience',
  MAX_AGE: 'Age limit',
  CERTIFICATE: 'Certificate / License',
  POLITICAL_STATUS: 'Political status',
}

export const STAGE_LABELS: Record<AnalysisStage, string> = {
  FINDING_JOBS: 'Finding jobs in your submission…',
  READING_REQUIREMENTS: 'Reading and verifying eligibility requirements…',
}

export const VERDICT_META: Record<
  Verdict,
  { label: string; symbol: string; tone: 'eligible' | 'not-eligible' | 'unclear' }
> = {
  ELIGIBLE: {
    label: 'Eligible',
    symbol: '✓',
    tone: 'eligible',
  },
  NOT_ELIGIBLE: {
    label: 'Not eligible',
    symbol: '✕',
    tone: 'not-eligible',
  },
  UNCLEAR: {
    label: 'Unclear',
    symbol: '?',
    tone: 'unclear',
  },
}

export const CHECK_RESULT_META: Record<
  CheckResultStatus,
  { label: string; symbol: string; tone: 'met' | 'not-met' | 'unclear' | 'not-stated' }
> = {
  MET: {
    label: 'Met',
    symbol: '✓',
    tone: 'met',
  },
  NOT_MET: {
    label: 'Not met',
    symbol: '✕',
    tone: 'not-met',
  },
  UNCLEAR: {
    label: 'Unclear',
    symbol: '?',
    tone: 'unclear',
  },
  NOT_STATED: {
    label: 'Not stated',
    symbol: '—',
    tone: 'not-stated',
  },
}

export const MISSING_INFO_META: Record<
  MissingInfoSource,
  { badge: string; guidance: string }
> = {
  PROFILE: {
    badge: 'Missing: your profile',
    guidance: 'Add this field to your profile above and re-check eligibility.',
  },
  POSTING: {
    badge: 'Missing: posting clarity',
    guidance:
      'The job posting wording is ambiguous, lists another major name, or allows exceptions. Confirm directly with the employer.',
  },
  NOT_ASKED: {
    badge: 'Missing: not asked by CanIApply',
    guidance:
      'CanIApply does not collect this information. Check this requirement yourself against the original text.',
  },
}
