# CanIApply

**Paste a job posting or upload a job spreadsheet, and see which jobs you can actually apply for, with the original wording behind every answer.**

Built for Cosmo Hacks 2026 (College+ division). Theme: Tech for Student & Community Life.

> Work in progress. The status table below shows what works today.

## The problem

Job postings hide the rules that decide whether a student can apply at all: minimum degree, accepted majors, graduation year and work rights. In large recruitment spreadsheets, those rules are spread across long cells and many rows. Students spend hours reading, and can still miss the one line that rules them out.

## Who it is for

Built first for Chinese students applying both at home and abroad. They face two very different kinds of job posting:

- **At home:** large recruitment spreadsheets, often from state-owned companies, with rules on degree, major and graduation year.
- **Abroad:** English job ads, where work rights and visa sponsorship can decide everything.

CanIApply is designed to handle both with the same checks. It is not limited to one group: any student can use it to check a posting in English or Chinese.

## What it does

1. Upload an `.xls` or `.xlsx` job list, or paste a job posting.
2. Enter your degree, major, graduation year and work rights. If a job has an age limit or asks for work experience, the page asks for those too. Every field is optional.
3. Each job is marked **Eligible**, **Not eligible** or **Unclear**.
4. Open a job to see the reason for each check and the exact text it came from.

If something is missing or ambiguous, CanIApply says **Unclear** and explains what is missing. It does not guess.

## Status

| Feature | Status |
|---|---|
| Upload an Excel job list and extract jobs and requirements | Working on the page; tested with the fictional demo file |
| Paste a job posting | Working on the page; tested with short fictional postings |
| Eligibility check for degree, major, graduation year, work rights, age and work experience | Working on the page; rules covered by automated tests |
| Accuracy on real job postings from start to finish | Not yet measured |

## How it works

The AI model reads structure. Ordinary code makes the decisions.

- **Finding jobs:** the model looks at the spreadsheet through a small set of read-only tools and proposes a plan: which sheet holds jobs, and which column means what. Code validates the plan and copies the data from the cells.
- **Reading requirements:** the model splits long requirement text into conditions and quotes the source for each one. Code rejects a condition if the quote is not in the original text or does not support the value.
- **Checking eligibility:** fixed rules, not the model, decide the result.

**Stack:** Java 21, Spring Boot 4.2, Spring AI, Apache POI, Vue 3, TypeScript, Vite.

## Run it locally

You need Java 21, Maven, Node.js 24 and an Alibaba Cloud Model Studio (DashScope) API key. No database is needed.

1. Create `backend/.env`. Git ignores this file.

   ```
   DASHSCOPE_API_KEY=your-key
   ```

2. Start the backend:

   ```
   cd backend
   mvn spring-boot:run
   ```

3. In a second terminal, start the page and open the address it prints:

   ```
   cd frontend
   npm install
   npm run dev
   ```

`backend/demo/demo.xlsx` is a small job list with fictional employers that you can upload. Analyzing a file calls a paid model.

To look at the page without a backend or an API key, run `npm run dev:demo` instead. It uses simulated data and says so on the page.

## Limits

- Results are guidance only. Always check the official posting.
- Majors are compared by name. A different name gives **Unclear**, even if the fields are closely related.
- Work experience is self-reported. You need to judge whether it is relevant to the job.
- If a posting gives a minimum age but no maximum, the result is **Unclear** at best.
- Certificates and political status are shown but not checked, because the app does not ask for them.
- Unusual wording can be missed. For example, a minimum age given only as a date of birth or as "adults only" is not checked.
- Preferred qualifications, such as "Master's preferred", are sometimes not listed. They never rule you out.
- PDFs and images are not supported.

## Privacy

There are no accounts and no database. Analysis results stay in the server's memory for up to about an hour after they finish, or until it restarts. The job text you submit is sent to the AI model for processing.

## AI disclosure

AI tools were used heavily in this project.

| Tool | How it was used |
|---|---|
| Claude | Product planning, documentation, and backend code and tests |
| Gemini | Frontend code, and a review of test coverage |
| Orca | Coordinating the Claude and Gemini agents |
| Qwen (`qwen3.7-plus-2026-05-26`) | Inside the app: reading spreadsheet structure and splitting requirements into conditions |

The project owner set the scope, made the product decisions and approved the plan.
