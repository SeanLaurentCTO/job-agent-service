/**
 * API contract types for CanIApply.
 * Strictly aligned with progress-books/接口约定.md (v2, 2026-12-31).
 */

export const MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024 // 10 MB
export const MAX_TEXT_LENGTH = 20_000
export const MAX_MAJOR_LENGTH = 100
export const MIN_GRADUATION_YEAR = 1950
export const MAX_GRADUATION_YEAR = 2100
export const MIN_AGE = 14
export const MAX_AGE = 100
export const MIN_EXPERIENCE_YEARS = 0
export const MAX_EXPERIENCE_YEARS = 60
export const POLL_INTERVAL_MS = 2_000

export type ApiErrorCode =
  | 'INVALID_REQUEST'
  | 'FILE_EMPTY'
  | 'FILE_TYPE_UNSUPPORTED'
  | 'FILE_UNREADABLE'
  | 'FILE_TOO_LARGE'
  | 'ANALYSIS_NOT_FOUND'
  | 'ANALYSIS_NOT_READY'
  | 'TOO_MANY_ANALYSES'
  | 'INTERNAL_ERROR'

export interface ApiErrorBody {
  code: ApiErrorCode | string
  message: string
}

export type SourceType = 'EXCEL' | 'TEXT'
export type AnalysisStatus = 'RUNNING' | 'COMPLETED' | 'FAILED'
export type AnalysisStage = 'FINDING_JOBS' | 'READING_REQUIREMENTS'

export type AnalysisErrorCode =
  | 'MODEL_UNAVAILABLE'
  | 'MODEL_TIMEOUT'
  | 'NO_JOBS_FOUND'
  | 'INTERNAL_ERROR'

export interface AnalysisError {
  code: AnalysisErrorCode | string
  message: string
}

export type ConditionType =
  | 'EDUCATION'
  | 'MAJOR'
  | 'GRADUATION_YEAR'
  | 'WORK_RIGHTS'
  | 'EXPERIENCE'
  | 'MAX_AGE'
  | 'CERTIFICATE'
  | 'POLITICAL_STATUS'

export type EducationLevel = 'ASSOCIATE' | 'BACHELOR' | 'MASTER' | 'DOCTOR'

export type JobWorkRightsValue = 'CITIZEN' | 'CITIZEN_OR_PR' | 'NO_SPONSORSHIP'

export type ProfileWorkRights =
  | 'CITIZEN'
  | 'PERMANENT_RESIDENT'
  | 'FULL_WORK_RIGHTS'
  | 'LIMITED_WORK_RIGHTS'
  | 'NEEDS_SPONSORSHIP'

export interface JobCondition {
  type: ConditionType
  value: string
  required: boolean
  relaxable: boolean
  evidence: string
}

export interface AnalyzedJob {
  id: string
  title: string
  employer: string | null
  location: string | null
  sheetName: string | null
  rowNo: number | null
  sourceText: string | null
  complete: boolean
  conditions: JobCondition[]
}

export interface CreateAnalysisResponse {
  id: string
}

export interface AnalysisResponse {
  id: string
  sourceType: SourceType
  sourceName: string | null
  status: AnalysisStatus
  stage: AnalysisStage | null
  elapsedSeconds: number
  error: AnalysisError | null
  notices: string[]
  jobs: AnalyzedJob[]
}

export interface MatchProfile {
  education: EducationLevel | null
  major: string | null
  graduationYear: number | null
  workRights: ProfileWorkRights | null
  age: number | null
  experienceYears: number | null
}

export type Verdict = 'ELIGIBLE' | 'NOT_ELIGIBLE' | 'UNCLEAR'
export type CheckResultStatus = 'MET' | 'NOT_MET' | 'UNCLEAR' | 'NOT_STATED'
export type MissingInfoSource = 'PROFILE' | 'POSTING' | 'NOT_ASKED'

export interface RequirementCheck {
  type: ConditionType
  result: CheckResultStatus
  reason: string
  missingInfo: MissingInfoSource | null
  evidence: string[]
}

export interface JobMatchResult {
  jobId: string
  verdict: Verdict
  summary: string
  checks: RequirementCheck[]
}

export interface MatchResponse {
  results: JobMatchResult[]
}
