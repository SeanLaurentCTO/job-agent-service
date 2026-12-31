import {
  MAX_AGE,
  MAX_EXPERIENCE_YEARS,
  MAX_FILE_SIZE_BYTES,
  MAX_MAJOR_LENGTH,
  MAX_TEXT_LENGTH,
  MIN_AGE,
  MIN_EXPERIENCE_YEARS,
  MIN_GRADUATION_YEAR,
  MAX_GRADUATION_YEAR,
  type AnalysisResponse,
  type AnalyzedJob,
  type ConditionType,
  type CreateAnalysisResponse,
  type EducationLevel,
  type JobCondition,
  type JobMatchResult,
  type MatchProfile,
  type MatchResponse,
  type RequirementCheck,
  type SourceType,
  type Verdict,
} from '../types/api'
import { ApiRequestError, type AnalysisApiClient } from './apiTypes'

/**
 * Simulated backend data for Demo mode ONLY (enabled explicitly via VITE_USE_MOCK=true).
 * All organizations, job titles, and requirement excerpts are fictional demo fixtures.
 */

export const DEMO_TEXT_PRESETS = {
  mixed: `HarbourGrid Energy Pty Ltd — Graduate Software Engineer (Brisbane)
Requirements: Bachelor's degree or higher in Computer Science or Software Engineering. Graduating in 2026 or 2027. Must hold valid Australian working rights without requiring visa sponsorship.

RedGum Transit Group — Sovereign Cloud Security Analyst (Canberra)
Requirements: Master's degree or PhD required. Major in Cybersecurity or closely related STEM field (exceptions may be considered for candidates with an exceptional security portfolio). Australian citizenship is mandatory for baseline security clearance.

北极星数科集团 — 人工智能算法工程师（校招，深圳）
任职要求：全日制本科及以上学历，计算机科学、人工智能或软件工程专业，2027届普通高校应届毕业生；具有2年以上机器学习或大模型相关项目开发经验；年龄不超过30周岁；中共党员优先。`,
  empty: '[demo:empty] Thank you for your interest in joining our talent community. No open positions are listed in this announcement.',
  fail: '[demo:fail] Simulated timeout scenario for testing analysis failure handling.',
} as const

interface MockSession {
  id: string
  sourceType: SourceType
  sourceName: string | null
  scenario: 'standard-excel' | 'standard-text' | 'empty' | 'fail'
  pollCount: number
  createdAtMs: number
}

const sessions = new Map<string, MockSession>()
let sessionCounter = 1

const EDUCATION_RANK: Record<EducationLevel, number> = {
  ASSOCIATE: 1,
  BACHELOR: 2,
  MASTER: 3,
  DOCTOR: 4,
}

const CORE_TYPES: ConditionType[] = [
  'EDUCATION',
  'MAJOR',
  'GRADUATION_YEAR',
  'WORK_RIGHTS',
]

const EXTRA_TYPES: ConditionType[] = [
  'EXPERIENCE',
  'MAX_AGE',
  'CERTIFICATE',
  'POLITICAL_STATUS',
]

function buildExcelDemoJobs(): AnalyzedJob[] {
  return [
    {
      id: 'demo-excel-1',
      title: 'Software Engineer — Graduate Program',
      employer: 'HarbourGrid Energy Pty Ltd',
      location: 'Brisbane',
      sheetName: 'Graduate Roles',
      rowNo: 3,
      sourceText:
        "Bachelor's degree or higher in Computer Science or Software Engineering. Graduating in 2026 or 2027. Must hold valid Australian working rights without requiring visa sponsorship.",
      complete: true,
      conditions: [
        {
          type: 'EDUCATION',
          value: 'BACHELOR',
          required: true,
          relaxable: false,
          evidence: "Bachelor's degree or higher in Computer Science or Software Engineering",
        },
        {
          type: 'MAJOR',
          value: 'Computer Science',
          required: true,
          relaxable: false,
          evidence: 'Computer Science or Software Engineering',
        },
        {
          type: 'MAJOR',
          value: 'Software Engineering',
          required: true,
          relaxable: false,
          evidence: 'Computer Science or Software Engineering',
        },
        {
          type: 'GRADUATION_YEAR',
          value: '2026',
          required: true,
          relaxable: false,
          evidence: 'Graduating in 2026 or 2027',
        },
        {
          type: 'GRADUATION_YEAR',
          value: '2027',
          required: true,
          relaxable: false,
          evidence: 'Graduating in 2026 or 2027',
        },
        {
          type: 'WORK_RIGHTS',
          value: 'NO_SPONSORSHIP',
          required: true,
          relaxable: false,
          evidence:
            'Must hold valid Australian working rights without requiring visa sponsorship',
        },
      ],
    },
    {
      id: 'demo-excel-2',
      title: 'Cybersecurity Analyst — Sovereign Cloud',
      employer: 'RedGum Transit Group',
      location: 'Canberra',
      sheetName: 'Graduate Roles',
      rowNo: 4,
      sourceText:
        "Master's degree or PhD required. Major in Cybersecurity or closely related STEM discipline (exceptions may be considered for strong portfolio). Australian citizenship is mandatory for baseline security clearance.",
      complete: true,
      conditions: [
        {
          type: 'EDUCATION',
          value: 'MASTER',
          required: true,
          relaxable: false,
          evidence: "Master's degree or PhD required",
        },
        {
          type: 'MAJOR',
          value: 'Cybersecurity',
          required: true,
          relaxable: true,
          evidence:
            'Major in Cybersecurity or closely related STEM discipline (exceptions may be considered for strong portfolio)',
        },
        {
          type: 'WORK_RIGHTS',
          value: 'CITIZEN',
          required: true,
          relaxable: false,
          evidence:
            'Australian citizenship is mandatory for baseline security clearance',
        },
      ],
    },
    {
      id: 'demo-excel-3',
      title: '人工智能算法工程师（校招）',
      employer: '北极星数科集团',
      location: '深圳 / Shenzhen',
      sheetName: '研发岗位',
      rowNo: 5,
      sourceText:
        '1. 全日制本科及以上学历，计算机科学、人工智能或软件工程专业；2. 2027届普通高校应届毕业生；3. 具有2年以上机器学习或大模型相关项目开发经验；4. 年龄不超过30周岁；5. 中共党员优先。',
      complete: true,
      conditions: [
        {
          type: 'EDUCATION',
          value: 'BACHELOR',
          required: true,
          relaxable: false,
          evidence: '全日制本科及以上学历',
        },
        {
          type: 'MAJOR',
          value: 'Computer Science',
          required: true,
          relaxable: false,
          evidence: '计算机科学、人工智能或软件工程专业',
        },
        {
          type: 'MAJOR',
          value: '计算机科学',
          required: true,
          relaxable: false,
          evidence: '计算机科学、人工智能或软件工程专业',
        },
        {
          type: 'GRADUATION_YEAR',
          value: '2027',
          required: true,
          relaxable: false,
          evidence: '2027届普通高校应届毕业生',
        },
        {
          type: 'EXPERIENCE',
          value: '2',
          required: true,
          relaxable: false,
          evidence: '具有2年以上机器学习或大模型相关项目开发经验',
        },
        {
          type: 'MAX_AGE',
          value: '30',
          required: true,
          relaxable: false,
          evidence: '年龄不超过30周岁',
        },
        {
          type: 'POLITICAL_STATUS',
          value: '中共党员',
          required: false,
          relaxable: false,
          evidence: '中共党员优先',
        },
      ],
    },
    {
      id: 'demo-excel-4',
      title:
        'Graduate Systems Architect — Regional Infrastructure, Distributed Telemetry & Cross-Functional Platform Reliability Program (Long Title Verification)',
      employer: 'Southern Cross BioLabs International Research Consortium',
      location: 'Melbourne / Sydney / Hybrid across ANZ',
      sheetName: 'Specialised Tracks',
      rowNo: 7,
      sourceText:
        'A recognised Bachelor degree (Honours preferred) from an accredited university, or equivalent overseas qualification verified by an approved assessment body; applicants who have completed coursework and are awaiting formal conferral prior to the February intake may also be considered subject to final academic transcript verification. Major in Data Science, Applied Mathematics, or closely related quantitative field; candidates from other disciplines with demonstrable production engineering projects may be considered on a case-by-case basis. 2027 graduates preferred. Applicants must be an Australian citizen or permanent resident at the time of application. Valid AWS Solutions Architect Associate certification required before commencement. Additional domain-specific security and laboratory onboarding requirements apply as detailed in Appendix C of the official handbook (see https://careers.example.invalid/southern-cross-biolabs/programs/2027-graduate-systems-architect-regional-infrastructure-reliability-detailed-handbook).',
      complete: false,
      conditions: [
        {
          type: 'EDUCATION',
          value: 'BACHELOR',
          required: true,
          relaxable: false,
          evidence:
            'A recognised Bachelor degree (Honours preferred) from an accredited university, or equivalent overseas qualification verified by an approved assessment body; applicants who have completed coursework and are awaiting formal conferral prior to the February intake may also be considered subject to final academic transcript verification.',
        },
        {
          type: 'MAJOR',
          value: 'Data Science',
          required: true,
          relaxable: true,
          evidence:
            'Major in Data Science, Applied Mathematics, or closely related quantitative field; candidates from other disciplines with demonstrable production engineering projects may be considered on a case-by-case basis.',
        },
        {
          type: 'GRADUATION_YEAR',
          value: '2027',
          required: false,
          relaxable: false,
          evidence: '2027 graduates preferred.',
        },
        {
          type: 'WORK_RIGHTS',
          value: 'CITIZEN_OR_PR',
          required: true,
          relaxable: false,
          evidence:
            'Applicants must be an Australian citizen or permanent resident at the time of application.',
        },
        {
          type: 'CERTIFICATE',
          value: 'AWS Solutions Architect Associate',
          required: true,
          relaxable: false,
          evidence:
            'Valid AWS Solutions Architect Associate certification required before commencement.',
        },
      ],
    },
    {
      id: 'demo-excel-5',
      title: 'Data Operations Intern',
      employer: 'Pacific Breeze Logistics',
      location: 'Sydney',
      sheetName: 'Internships',
      rowNo: 12,
      sourceText:
        "Currently enrolled in or completed a Bachelor's degree. Open to all majors. Must have valid working rights; no visa sponsorship available.",
      complete: true,
      conditions: [
        {
          type: 'EDUCATION',
          value: 'BACHELOR',
          required: true,
          relaxable: false,
          evidence: "Currently enrolled in or completed a Bachelor's degree.",
        },
        {
          type: 'WORK_RIGHTS',
          value: 'NO_SPONSORSHIP',
          required: true,
          relaxable: false,
          evidence: 'Must have valid working rights; no visa sponsorship available.',
        },
      ],
    },
  ]
}

function buildTextDemoJobs(): AnalyzedJob[] {
  const jobs = buildExcelDemoJobs().slice(0, 4)
  return jobs.map((job, idx) => ({
    ...job,
    id: `demo-text-${idx + 1}`,
    sheetName: null,
    rowNo: null,
  }))
}

function uniqueEvidence(conditions: JobCondition[]): string[] {
  const seen = new Set<string>()
  const out: string[] = []
  for (const c of conditions) {
    if (c.evidence && !seen.has(c.evidence)) {
      seen.add(c.evidence)
      out.push(c.evidence)
    }
  }
  return out
}

function normalizeText(value: string): string {
  return value.trim().toLowerCase()
}

function evaluateCoreCheck(
  type: ConditionType,
  allOfType: JobCondition[],
  profile: MatchProfile,
): RequirementCheck {
  const required = allOfType.filter((c) => c.required)
  const preferred = allOfType.filter((c) => !c.required)

  if (required.length === 0) {
    if (preferred.length > 0) {
      return {
        type,
        result: 'NOT_STATED',
        reason:
          'Only a preference is mentioned (not a mandatory requirement), so it does not disqualify you.',
        missingInfo: null,
        evidence: uniqueEvidence(preferred),
      }
    }
    return {
      type,
      result: 'NOT_STATED',
      reason: 'The posting did not state a mandatory requirement for this item.',
      missingInfo: null,
      evidence: [],
    }
  }

  const evidence = uniqueEvidence(required)

  if (type === 'EDUCATION') {
    const distinctValues = [...new Set(required.map((c) => c.value))]
    if (distinctValues.length > 1) {
      return {
        type,
        result: 'UNCLEAR',
        reason:
          'Multiple different mandatory education levels were listed in the posting.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (!profile.education) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Add your education level to check this requirement.',
        missingInfo: 'PROFILE',
        evidence,
      }
    }
    const targetLevel = distinctValues[0] as EducationLevel
    const userRank = EDUCATION_RANK[profile.education]
    const reqRank = EDUCATION_RANK[targetLevel] ?? 0
    if (userRank >= reqRank) {
      return {
        type,
        result: 'MET',
        reason: `Your education meets the minimum requirement (${targetLevel.toLowerCase()} or above).`,
        missingInfo: null,
        evidence,
      }
    }
    if (required.some((c) => c.relaxable)) {
      return {
        type,
        result: 'UNCLEAR',
        reason:
          'Your education is below the stated level, but the posting indicates exceptions may be considered.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    return {
      type,
      result: 'NOT_MET',
      reason: `This role requires at least a ${targetLevel.toLowerCase()} degree.`,
      missingInfo: null,
      evidence,
    }
  }

  if (type === 'MAJOR') {
    if (!profile.major || !profile.major.trim()) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Add your major or field of study to check this requirement.',
        missingInfo: 'PROFILE',
        evidence,
      }
    }
    const userMajor = normalizeText(profile.major)
    const matched = required.some((c) => normalizeText(c.value) === userMajor)
    if (matched) {
      return {
        type,
        result: 'MET',
        reason: `Your major (${profile.major.trim()}) matches the posting requirement.`,
        missingInfo: null,
        evidence,
      }
    }
    return {
      type,
      result: 'UNCLEAR',
      reason: `The posting lists "${required.map((c) => c.value).join(', ')}", which does not exactly match "${profile.major.trim()}". Confirm whether your degree counts as related.`,
      missingInfo: 'POSTING',
      evidence,
    }
  }

  if (type === 'GRADUATION_YEAR') {
    if (profile.graduationYear === null) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Add your graduation year to check this requirement.',
        missingInfo: 'PROFILE',
        evidence,
      }
    }
    const yearStr = String(profile.graduationYear)
    if (required.some((c) => c.value === yearStr)) {
      return {
        type,
        result: 'MET',
        reason: `Your graduation year (${yearStr}) matches the required cohort.`,
        missingInfo: null,
        evidence,
      }
    }
    if (required.some((c) => c.relaxable)) {
      return {
        type,
        result: 'UNCLEAR',
        reason: `The posting targets ${required.map((c) => c.value).join(' / ')} graduates, but mentions flexibility.`,
        missingInfo: 'POSTING',
        evidence,
      }
    }
    return {
      type,
      result: 'NOT_MET',
      reason: `This role requires graduation in ${required.map((c) => c.value).join(' or ')}.`,
      missingInfo: null,
      evidence,
    }
  }

  // WORK_RIGHTS
  const distinctRights = [...new Set(required.map((c) => c.value))]
  if (distinctRights.length > 1) {
    return {
      type,
      result: 'UNCLEAR',
      reason: 'Multiple different work rights requirements were listed in the posting.',
      missingInfo: 'POSTING',
      evidence,
    }
  }
  if (!profile.workRights) {
    return {
      type,
      result: 'UNCLEAR',
      reason: 'Add your work rights (for the country where the job is located) to check this requirement.',
      missingInfo: 'PROFILE',
      evidence,
    }
  }

  const req = distinctRights[0]
  const userRights = profile.workRights
  const isRelaxable = required.some((c) => c.relaxable)

  if (req === 'CITIZEN') {
    if (userRights === 'CITIZEN') {
      return {
        type,
        result: 'MET',
        reason: 'Your citizenship meets the mandatory requirement.',
        missingInfo: null,
        evidence,
      }
    }
    return isRelaxable
      ? {
          type,
          result: 'UNCLEAR',
          reason:
            'Citizenship is required, though the posting mentions possible exceptions.',
          missingInfo: 'POSTING',
          evidence,
        }
      : {
          type,
          result: 'NOT_MET',
          reason: "This role requires citizenship in the job's country.",
          missingInfo: null,
          evidence,
        }
  }

  if (req === 'CITIZEN_OR_PR') {
    if (userRights === 'CITIZEN' || userRights === 'PERMANENT_RESIDENT') {
      return {
        type,
        result: 'MET',
        reason: 'Your citizenship or permanent residency meets this requirement.',
        missingInfo: null,
        evidence,
      }
    }
    return isRelaxable
      ? {
          type,
          result: 'UNCLEAR',
          reason:
            'Citizenship or permanent residency is stated, with possible exceptions noted.',
          missingInfo: 'POSTING',
          evidence,
        }
      : {
          type,
          result: 'NOT_MET',
          reason: "This role requires citizenship or permanent residency in the job's country.",
          missingInfo: null,
          evidence,
        }
  }

  // NO_SPONSORSHIP
  if (
    userRights === 'CITIZEN' ||
    userRights === 'PERMANENT_RESIDENT' ||
    userRights === 'FULL_WORK_RIGHTS'
  ) {
    return {
      type,
      result: 'MET',
      reason: 'Your unrestricted work rights meet the no-sponsorship requirement.',
      missingInfo: null,
      evidence,
    }
  }
  if (userRights === 'LIMITED_WORK_RIGHTS') {
    return {
      type,
      result: 'UNCLEAR',
      reason:
        'You have limited work rights; confirm with the employer whether hour or visa duration limits are accepted.',
      missingInfo: 'POSTING',
      evidence,
    }
  }
  return isRelaxable
    ? {
        type,
        result: 'UNCLEAR',
        reason: 'Visa sponsorship is not generally provided, though exceptions may exist.',
        missingInfo: 'POSTING',
        evidence,
      }
    : {
        type,
        result: 'NOT_MET',
        reason: 'This role does not provide visa sponsorship.',
        missingInfo: null,
        evidence,
      }
}

function evaluateExtraCheck(
  type: ConditionType,
  requiredExtras: JobCondition[],
  profile: MatchProfile,
): RequirementCheck {
  const evidence = uniqueEvidence(requiredExtras)
  const isRelaxable = requiredExtras.some((c) => c.relaxable)
  const distinctValues = [...new Set(requiredExtras.map((c) => c.value))]

  if (type === 'MAX_AGE') {
    if (distinctValues.length > 1) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Multiple different age limits were listed in the posting.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (profile.age === null || profile.age === undefined) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Add your age to check this requirement.',
        missingInfo: 'PROFILE',
        evidence,
      }
    }
    const maxAge = Number(distinctValues[0])
    if (!Number.isFinite(maxAge)) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'The age requirement wording is not a clear number.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (profile.age < maxAge) {
      return {
        type,
        result: 'MET',
        reason: `Your age (${profile.age}) is below the stated limit (${maxAge}).`,
        missingInfo: null,
        evidence,
      }
    }
    if (profile.age === maxAge) {
      return {
        type,
        result: 'UNCLEAR',
        reason: `Your age (${profile.age}) equals the stated limit (${maxAge}). Confirm with the employer whether the limit is inclusive and how the cutoff date is calculated.`,
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (isRelaxable) {
      return {
        type,
        result: 'UNCLEAR',
        reason: `Your age (${profile.age}) is above the stated limit (${maxAge}), though exceptions may be considered.`,
        missingInfo: 'POSTING',
        evidence,
      }
    }
    return {
      type,
      result: 'NOT_MET',
      reason: `Your age (${profile.age}) exceeds the stated limit (${maxAge}).`,
      missingInfo: null,
      evidence,
    }
  }

  if (type === 'EXPERIENCE') {
    if (distinctValues.length > 1) {
      return {
        type,
        result: 'UNCLEAR',
        reason:
          'Multiple different work experience minimums were listed in the posting.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (
      profile.experienceYears === null ||
      profile.experienceYears === undefined
    ) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'Add your work experience to check this requirement.',
        missingInfo: 'PROFILE',
        evidence,
      }
    }
    const minYears = Number(distinctValues[0])
    if (!Number.isFinite(minYears)) {
      return {
        type,
        result: 'UNCLEAR',
        reason: 'The work experience requirement is not a clear number of years.',
        missingInfo: 'POSTING',
        evidence,
      }
    }
    if (profile.experienceYears >= minYears) {
      return {
        type,
        result: 'MET',
        reason: `Your years of experience (${profile.experienceYears}) meet the minimum (${minYears}+ years). Please verify that your experience is relevant to this role.`,
        missingInfo: null,
        evidence,
      }
    }
    if (isRelaxable) {
      return {
        type,
        result: 'UNCLEAR',
        reason: `Your experience (${profile.experienceYears} years) is below the stated ${minYears}+ years, though exceptions may be considered.`,
        missingInfo: 'POSTING',
        evidence,
      }
    }
    return {
      type,
      result: 'NOT_MET',
      reason: `This role requires at least ${minYears} year${minYears === 1 ? '' : 's'} of relevant work experience.`,
      missingInfo: null,
      evidence,
    }
  }

  return {
    type,
    result: 'UNCLEAR',
    reason:
      'This posting includes a mandatory requirement that CanIApply does not ask for. Please verify it manually.',
    missingInfo: 'NOT_ASKED',
    evidence,
  }
}

function evaluateJob(job: AnalyzedJob, profile: MatchProfile): JobMatchResult {
  const checks: RequirementCheck[] = []

  for (const coreType of CORE_TYPES) {
    const matching = job.conditions.filter((c) => c.type === coreType)
    checks.push(evaluateCoreCheck(coreType, matching, profile))
  }

  for (const extraType of EXTRA_TYPES) {
    const requiredExtras = job.conditions.filter(
      (c) => c.type === extraType && c.required,
    )
    if (requiredExtras.length > 0) {
      checks.push(evaluateExtraCheck(extraType, requiredExtras, profile))
    }
  }

  const hasNotMet = checks.some((c) => c.result === 'NOT_MET')
  const hasUnclear = checks.some((c) => c.result === 'UNCLEAR')
  const allCoreNotStated = checks
    .slice(0, 4)
    .every((c) => c.result === 'NOT_STATED')

  let verdict: Verdict
  let summary: string

  if (hasNotMet) {
    verdict = 'NOT_ELIGIBLE'
    const failedTypes = checks
      .filter((c) => c.result === 'NOT_MET')
      .map((c) => c.type.toLowerCase().replace('_', ' '))
    summary = `Does not meet mandatory requirements: ${failedTypes.join(', ')}.`
  } else if (hasUnclear || !job.complete || allCoreNotStated) {
    verdict = 'UNCLEAR'
    const reasons: string[] = []
    if (!job.complete) {
      reasons.push('some requirements could not be extracted completely')
    }
    const profileMissing = checks.filter((c) => c.missingInfo === 'PROFILE')
    const postingMissing = checks.filter((c) => c.missingInfo === 'POSTING')
    const notAsked = checks.filter((c) => c.missingInfo === 'NOT_ASKED')
    if (profileMissing.length > 0) {
      reasons.push(
        `missing from your profile (${profileMissing.map((c) => c.type.toLowerCase().replace('_', ' ')).join(', ')})`,
      )
    }
    if (postingMissing.length > 0) {
      reasons.push(
        `needs confirmation against posting (${postingMissing.map((c) => c.type.toLowerCase().replace('_', ' ')).join(', ')})`,
      )
    }
    if (notAsked.length > 0) {
      reasons.push(
        `additional mandatory checks not collected (${notAsked.map((c) => c.type.toLowerCase().replace('_', ' ')).join(', ')})`,
      )
    }
    if (allCoreNotStated && reasons.length === 0) {
      reasons.push('none of the four core criteria were stated in the posting')
    }
    summary = `Manual check needed: ${reasons.join('; ')}.`
  } else {
    verdict = 'ELIGIBLE'
    summary = 'All stated mandatory requirements match your profile.'
  }

  return {
    jobId: job.id,
    verdict,
    summary,
    checks,
  }
}

function delay(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(new DOMException('Request aborted', 'AbortError'))
      return
    }
    const timer = window.setTimeout(() => {
      signal?.removeEventListener('abort', onAbort)
      resolve()
    }, ms)
    const onAbort = () => {
      window.clearTimeout(timer)
      reject(new DOMException('Request aborted', 'AbortError'))
    }
    signal?.addEventListener('abort', onAbort, { once: true })
  })
}

export const mockApiClient: AnalysisApiClient = {
  async submitExcel(file: File, signal?: AbortSignal): Promise<CreateAnalysisResponse> {
    await delay(180, signal)
    if (file.size === 0) {
      throw new ApiRequestError(
        'FILE_EMPTY',
        'The uploaded file is empty. Please choose a valid .xls or .xlsx spreadsheet.',
        400,
      )
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      throw new ApiRequestError(
        'FILE_TOO_LARGE',
        'File exceeds the 10 MB limit. Please upload a smaller spreadsheet.',
        413,
      )
    }
    const lowerName = file.name.toLowerCase()
    if (!lowerName.endsWith('.xls') && !lowerName.endsWith('.xlsx')) {
      throw new ApiRequestError(
        'FILE_TYPE_UNSUPPORTED',
        'Unsupported file type. Please upload an .xls or .xlsx file.',
        400,
      )
    }
    const id = `demo-analysis-${sessionCounter++}-${Date.now()}`
    const scenario = lowerName.includes('fail')
      ? 'fail'
      : lowerName.includes('empty')
        ? 'empty'
        : 'standard-excel'
    sessions.set(id, {
      id,
      sourceType: 'EXCEL',
      sourceName: file.name,
      scenario,
      pollCount: 0,
      createdAtMs: Date.now(),
    })
    return { id }
  },

  async submitText(text: string, signal?: AbortSignal): Promise<CreateAnalysisResponse> {
    await delay(180, signal)
    const trimmed = text.trim()
    if (trimmed.length === 0 || trimmed.length > MAX_TEXT_LENGTH) {
      throw new ApiRequestError(
        'INVALID_REQUEST',
        `Please paste between 1 and ${MAX_TEXT_LENGTH.toLocaleString()} characters.`,
        400,
      )
    }
    const id = `demo-analysis-${sessionCounter++}-${Date.now()}`
    const lower = trimmed.toLowerCase()
    const scenario = lower.includes('[demo:fail]')
      ? 'fail'
      : lower.includes('[demo:empty]')
        ? 'empty'
        : 'standard-text'
    sessions.set(id, {
      id,
      sourceType: 'TEXT',
      sourceName: 'Pasted text',
      scenario,
      pollCount: 0,
      createdAtMs: Date.now(),
    })
    return { id }
  },

  async getAnalysis(id: string, signal?: AbortSignal): Promise<AnalysisResponse> {
    await delay(160, signal)
    const session = sessions.get(id)
    if (!session) {
      throw new ApiRequestError(
        'ANALYSIS_NOT_FOUND',
        'This analysis could not be found or has expired.',
        404,
      )
    }

    session.pollCount += 1
    const elapsedSeconds = Math.max(
      1,
      Math.round((Date.now() - session.createdAtMs) / 1000) + (session.pollCount - 1),
    )

    if (session.pollCount === 1) {
      return {
        id: session.id,
        sourceType: session.sourceType,
        sourceName: session.sourceName,
        status: 'RUNNING',
        stage: 'FINDING_JOBS',
        elapsedSeconds,
        error: null,
        notices: [],
        jobs: [],
      }
    }

    if (session.pollCount === 2) {
      return {
        id: session.id,
        sourceType: session.sourceType,
        sourceName: session.sourceName,
        status: 'RUNNING',
        stage: 'READING_REQUIREMENTS',
        elapsedSeconds,
        error: null,
        notices: [],
        jobs: [],
      }
    }

    if (session.scenario === 'fail') {
      return {
        id: session.id,
        sourceType: session.sourceType,
        sourceName: session.sourceName,
        status: 'FAILED',
        stage: null,
        elapsedSeconds,
        error: {
          code: 'MODEL_TIMEOUT',
          message:
            'The AI model took too long to finish analyzing this input. Please try a smaller file or shorter posting text.',
        },
        notices: [],
        jobs: [],
      }
    }

    if (session.scenario === 'empty') {
      return {
        id: session.id,
        sourceType: session.sourceType,
        sourceName: session.sourceName,
        status: 'COMPLETED',
        stage: null,
        elapsedSeconds,
        error: null,
        notices: [
          'No structured job openings were detected in the provided content.',
        ],
        jobs: [],
      }
    }

    if (session.scenario === 'standard-excel') {
      return {
        id: session.id,
        sourceType: 'EXCEL',
        sourceName: session.sourceName,
        status: 'COMPLETED',
        stage: null,
        elapsedSeconds,
        error: null,
        notices: [
          'The hidden sheet "Draft_Archive" was not included.',
          'Row 7 in "Specialised Tracks" had ambiguous clauses; some requirements could not be extracted completely.',
        ],
        jobs: buildExcelDemoJobs(),
      }
    }

    return {
      id: session.id,
      sourceType: 'TEXT',
      sourceName: session.sourceName,
      status: 'COMPLETED',
      stage: null,
      elapsedSeconds,
      error: null,
      notices: [
        'One pasted role contained long appendix text; some requirements could not be extracted completely.',
      ],
      jobs: buildTextDemoJobs(),
    }
  },

  async matchAnalysis(
    id: string,
    profile: MatchProfile,
    signal?: AbortSignal,
  ): Promise<MatchResponse> {
    await delay(140, signal)
    const session = sessions.get(id)
    if (!session) {
      throw new ApiRequestError(
        'ANALYSIS_NOT_FOUND',
        'This analysis could not be found or has expired.',
        404,
      )
    }
    if (session.pollCount < 3 || session.scenario === 'fail') {
      throw new ApiRequestError(
        'ANALYSIS_NOT_READY',
        'The analysis is not ready for eligibility matching yet.',
        409,
      )
    }
    if (profile.major && profile.major.length > MAX_MAJOR_LENGTH) {
      throw new ApiRequestError(
        'INVALID_REQUEST',
        `Major must be ${MAX_MAJOR_LENGTH} characters or fewer.`,
        400,
      )
    }
    if (
      profile.graduationYear !== null &&
      (profile.graduationYear < MIN_GRADUATION_YEAR ||
        profile.graduationYear > MAX_GRADUATION_YEAR)
    ) {
      throw new ApiRequestError(
        'INVALID_REQUEST',
        `Graduation year must be between ${MIN_GRADUATION_YEAR} and ${MAX_GRADUATION_YEAR}.`,
        400,
      )
    }
    if (
      profile.age !== null &&
      profile.age !== undefined &&
      (!Number.isInteger(profile.age) ||
        profile.age < MIN_AGE ||
        profile.age > MAX_AGE)
    ) {
      throw new ApiRequestError(
        'INVALID_REQUEST',
        `Age must be a whole number between ${MIN_AGE} and ${MAX_AGE}.`,
        400,
      )
    }
    if (
      profile.experienceYears !== null &&
      profile.experienceYears !== undefined &&
      (!Number.isInteger(profile.experienceYears) ||
        profile.experienceYears < MIN_EXPERIENCE_YEARS ||
        profile.experienceYears > MAX_EXPERIENCE_YEARS)
    ) {
      throw new ApiRequestError(
        'INVALID_REQUEST',
        `Work experience must be a whole number between ${MIN_EXPERIENCE_YEARS} and ${MAX_EXPERIENCE_YEARS}.`,
        400,
      )
    }

    const jobs =
      session.scenario === 'empty'
        ? []
        : session.scenario === 'standard-excel'
          ? buildExcelDemoJobs()
          : buildTextDemoJobs()

    return {
      results: jobs.map((job) => evaluateJob(job, profile)),
    }
  },
}
