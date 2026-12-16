# India engineering job scout

The scout checks public Greenhouse and Lever boards for senior engineering openings in India. It scores new postings against your resume, saves successfully scored posting IDs in `data/seen_jobs.txt`, and writes matches of 75/100 or higher to `data/daily_matches.md`, highest score first.

## Run locally

1. Install a Java 21 JDK and Maven. Run `mvn -version` and confirm Maven is using Java 21.
2. Save your resume as UTF-8 plain text at `data/resume.txt`. The supplied PDF was extracted to that path in the original workspace. You can also provide the text in `SCOUT_RESUME_TEXT`, which takes precedence over the file.
3. Run the tests and live dry run from the repository root.

   ```sh
   mvn clean test
   mvn compile exec:java "-Dexec.args=--dry-run"
   ```

   The dry run fetches the Cloudflare Greenhouse board and prints the fetched and filtered counts. It requires no resume or credentials and writes neither output file.

   To check a different configured company, pass its token. This also verifies the description of the first eligible opening when there is one.

   ```sh
   mvn compile exec:java "-Dexec.args=--dry-run snowflake"
   ```

4. For a scored run, create a key in Google AI Studio and set it as `GEMINI_API_KEY` in your shell environment. Then run `mvn compile exec:java`. The scorer defaults to `gemini-3.5-flash-lite`. Locally you can set `GEMINI_MODEL` to another Gemini model that supports structured output. [Google AI Studio API keys](https://aistudio.google.com/apikey) · [Gemini structured output](https://ai.google.dev/gemini-api/docs/structured-output)

## Set up GitHub Actions

1. Push the project to the GitHub repository's default branch. Enable Actions for the repository and ensure its rules allow the workflow's `GITHUB_TOKEN` to push commits to the default branch. The workflow declares `contents: write`.
2. In the repository, go to **Settings → Secrets and variables → Actions → Secrets → New repository secret**. Add `GEMINI_API_KEY` and paste your Gemini key into **Secret**. Click **Add secret**. [GitHub repository secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets#creating-secrets-for-a-repository)
3. Add `SCOUT_RESUME_TEXT` the same way, using the contents of `data/resume.txt` as its value. The PDF and local text are Git-ignored by default. If your private repository already tracks `data/resume.txt`, the runner can read that file and you can omit the resume secret. Scoring sends the resume text and public job posting to Gemini.
4. For optional Telegram delivery, create a bot with **@BotFather**, then open the bot chat and send it a message. Use the Bot API's `getUpdates` method with your bot token and read `result[].message.chat.id`. Add repository secrets named `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` with those two values. When both secrets are set and there are matches, the bot sends the Markdown file to that chat. [Telegram bot setup](https://core.telegram.org/bots/tutorial) · [Telegram getUpdates](https://core.telegram.org/bots/api#getupdates)
5. Open **Actions → Daily job scout → Run workflow**, choose the default branch, and run it. Leave the dry-run input blank to score jobs, or enter a company token to check its live feed without writing a digest. The workflow is scheduled at 08:00 IST daily (`30 2 * * *` UTC). It tests before scoring and stages the state file and both digests. It pushes a commit only when those files have changes.

## Boards and scoring

Edit the `greenhouse`, `lever`, and `ashby` token arrays in [config/companies.json](config/companies.json). Use a public board token and check that its postings include India locations. Snowflake uses Ashby. The requested PhonePe and Razorpay Greenhouse tokens returned HTTP 404 when checked. Individual feed failures are logged and skipped. The run fails if no feed is available. [Greenhouse Job Board API](https://developers.greenhouse.io/job-board.html) · [Lever Postings API](https://github.com/lever/postings-api) · [Ashby Job Postings API](https://developers.ashbyhq.com/docs/public-job-posting-api)

The `careerSites` array enables the Amazon, Google, Microsoft, and Salesforce integrations. Google covers the first page of each targeted India search, in line with its restriction on automated pagination. Microsoft covers India software engineering and solutions architecture searches. Amazon covers India software development and solutions architecture categories. Salesforce uses Workday's India country filter. [Google crawler rules](https://www.google.com/robots.txt)

Akamai's public recruiting site returned HTTP 403 to automated requests. Its India postings can be viewed manually. [Akamai India careers](https://jobs.akamai.com/en/sites/CX_1/jobs?selectedLocationsFacet=300000000469285)

The title filter looks for engineering seniority and excludes internships, graduate roles, sales, marketing, frontend, and mobile roles. The location filter accepts explicit India or a target city, including Bangalore and Gurgaon aliases. A generic remote posting needs an India location signal to pass.

Gemini returns separate rubric scores. Java validates and adds them to produce the match score.

| Criterion | Points |
| --- | ---: |
| Core stack, including enterprise Java, SQL, Kafka, IBM MQ, Solace, and distributed systems | 40 |
| Level and scope, emphasizing Staff or Principal IC and Solutions Architect responsibilities | 30 |
| Domain, including payments, billing, FinTech, cloud infrastructure, and security | 20 |
| India location, favoring the target cities and Remote India | 10 |

Only successfully scored postings are marked seen, including those below 75. The scout retries temporary Gemini service failures and rate limits. If a server error persists after retries, the scout defers that company's remaining postings until the next run and continues scoring other companies. The run fails if three companies exhaust retries in a row without a successful score. The scout saves any completed scores. IDs are scoped to the provider and board. The digest accumulates new matches across runs on the same India calendar date.

`data/last_24_hours_matches.md` is a rolling backup of jobs fetched from live sources and newly scored at 75/100 or above. The 24-hour window starts when the scout records the match. Each full run removes entries that have reached 24 hours from the current file, while earlier Git commits retain their snapshots. Expiration leaves the scored IDs intact.
