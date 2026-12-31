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
  READING_REQUIREMENTS: 'Reading and extracting eligibility requirements…',
}

export interface ErrorPresentation {
  title: string
  fallbackMessage: string
  actionHint: string
}

export const ERROR_PRESENTATION_MAP: Record<string, ErrorPresentation> = {
  INVALID_REQUEST: {
    title: 'Invalid input',
    fallbackMessage: 'The request could not be accepted. Please check your input.',
    actionHint:
      'Your input is kept in Step 1. Check the file or pasted text (1 to 20,000 characters) and submit again.',
  },
  FILE_EMPTY: {
    title: 'Empty spreadsheet',
    fallbackMessage: 'The uploaded file is empty.',
    actionHint:
      'Choose a non-empty .xls or .xlsx spreadsheet in Step 1 and submit again.',
  },
  FILE_TYPE_UNSUPPORTED: {
    title: 'Unsupported file type',
    fallbackMessage: 'Only .xls and .xlsx spreadsheets are supported.',
    actionHint:
      'Export or save the file as .xls or .xlsx, or switch to Paste job text instead.',
  },
  FILE_UNREADABLE: {
    title: 'Could not read spreadsheet',
    fallbackMessage:
      'We could not read this file. It may be corrupted or password-protected.',
    actionHint:
      'Remove any password protection or re-save the file as .xlsx, or switch to Paste job text instead.',
  },
  FILE_TOO_LARGE: {
    title: 'File is too large',
    fallbackMessage: 'This file exceeds the 10 MB size limit.',
    actionHint:
      'Remove unneeded sheets or split the spreadsheet into a file under 10 MB, then upload again.',
  },
  ANALYSIS_NOT_FOUND: {
    title: 'Analysis no longer available',
    fallbackMessage:
      'This analysis could not be found or was cleared from temporary backend memory.',
    actionHint:
      'Waiting has stopped and your input is still in Step 1. Submit again to start a new analysis.',
  },
  ANALYSIS_NOT_READY: {
    title: 'Analysis is not ready',
    fallbackMessage:
      'Eligibility matching is only available after an analysis finishes successfully.',
    actionHint:
      'Wait for the current analysis to finish or submit your job posting again.',
  },
  TOO_MANY_ANALYSES: {
    title: 'Server is busy',
    fallbackMessage: 'Too many analyses are running at the same time.',
    actionHint:
      'Your input is kept in Step 1. Wait a moment and submit again.',
  },
  MODEL_UNAVAILABLE: {
    title: 'AI service temporarily unavailable',
    fallbackMessage: 'The AI model is currently unavailable.',
    actionHint:
      'Your input is kept in Step 1. Wait a moment and try submitting again.',
  },
  MODEL_TIMEOUT: {
    title: 'Analysis timed out',
    fallbackMessage:
      'The AI model took too long to finish analyzing this submission.',
    actionHint:
      'Your input is kept in Step 1. Try submitting again, or split a large spreadsheet or long posting into smaller parts.',
  },
  NO_JOBS_FOUND: {
    title: 'No job openings found',
    fallbackMessage:
      'No job openings could be identified in this submission.',
    actionHint:
      'Your input is kept in Step 1. Make sure the spreadsheet or pasted text includes job titles and requirements, then try again.',
  },
  NETWORK_ERROR: {
    title: 'Connection interrupted',
    fallbackMessage:
      'Unable to reach the CanIApply backend. Check your connection and confirm the server is running on http://localhost:8080.',
    actionHint:
      'Waiting has stopped and your input is still in Step 1. Check your connection or backend server, then submit again.',
  },
  INTERNAL_ERROR: {
    title: 'Could not complete request',
    fallbackMessage:
      'The server could not complete your request. Make sure the backend is running and try again.',
    actionHint:
      'Your input is kept in Step 1. Try submitting again once the server is available.',
  },
}

export function getErrorPresentation(
  code: string | null | undefined,
  serverMessage?: string | null,
): { title: string; message: string; actionHint: string } {
  const entry =
    (code && ERROR_PRESENTATION_MAP[code]) ||
    ERROR_PRESENTATION_MAP.INTERNAL_ERROR
  const trimmedMessage = serverMessage?.trim()
  return {
    title: entry.title,
    message:
      trimmedMessage && trimmedMessage.length > 0
        ? trimmedMessage
        : entry.fallbackMessage,
    actionHint: entry.actionHint,
  }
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

export const PROFILE_FIELD_NAMES: Partial<Record<ConditionType, string>> = {
  EDUCATION: 'Highest education',
  MAJOR: 'Major / Field of study',
  GRADUATION_YEAR: 'Graduation year',
  WORK_RIGHTS: 'Work rights',
  MAX_AGE: 'Age',
  EXPERIENCE: 'Relevant work experience',
}

export const MISSING_INFO_META: Record<
  MissingInfoSource,
  { badge: string; guidance: string }
> = {
  PROFILE: {
    badge: 'Missing: your profile',
    guidance: 'Add this field in Step 2 (Your background) above and re-check eligibility.',
  },
  POSTING: {
    badge: 'Missing: posting clarity',
    guidance:
      'The job posting wording is ambiguous, names a different major, or leaves room for exceptions. Check the original posting text below and confirm with the employer.',
  },
  NOT_ASKED: {
    badge: 'Missing: not collected by CanIApply',
    guidance:
      'CanIApply does not collect this information. Check this requirement yourself against the original text below.',
  },
}

export function getMissingInfoGuidance(
  source: MissingInfoSource,
  conditionType: ConditionType,
): { badge: string; guidance: string } {
  const meta = MISSING_INFO_META[source]
  if (source === 'PROFILE') {
    const fieldName = PROFILE_FIELD_NAMES[conditionType]
    if (fieldName) {
      return {
        badge: meta.badge,
        guidance: `Fill in "${fieldName}" in Step 2 (Your background) above and re-check eligibility.`,
      }
    }
  }
  return meta
}
