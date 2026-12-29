# ChoreMonkey

Chores aren't fun. Payday is.

ChoreMonkey is a web app for household chores and allowance. A family shares a list of chores, ticks them off, and at payday each person gets a salary slip that shows how the month went.

<img src="docs/images/dashboard.png" alt="The My Chores screen of an invented household: one overdue chore, three to do and one completed" width="320">

The household and the names in the picture are invented.

## What it does

- Chores can be one-time, daily, weekly (any day or set days) or every so many days.
- A chore can belong to one person, several people or everyone.
- Required chores that were missed show as overdue. Tap one to record it afterwards, or say you didn't do it.
- A required chore can be paused, for example over a holiday.
- Team, Activity and Admin screens, invite links, and a PIN for the household.
- Installs on a phone as a web app, and follows the device's light or dark setting.
- A read-only link lets a connected screen show today's chores. It never shows pay or money.

## How the allowance works

1. An admin sets each person's base salary and the day of the month that is payday (the 25th unless changed).
2. A required chore has a deduction. Each time it is missed in a pay period, that amount can come off the salary.
3. A bonus chore has a rate. Doing it adds that amount.
4. Doing an ordinary required chore adds no money. It is what the base salary is for.
5. Each person can have a multiplier for deductions and for bonuses.
6. An admin closes the period after payday. The amounts are then fixed, never below zero, and each person has a slip that can be printed.

ChoreMonkey only works the sums out. It does not move any money.

## How it is built

- `ChoreMonkey.ApiService`: .NET 10 minimal API.
- `ChoreMonkey.Core`: vertical slices under `Feature/`, one folder per command or view. State is derived from events.
- `ChoreMonkey.Events`: the events, stored as files.
- `nestle-together`: the web app (React, TypeScript, Tailwind, shadcn/ui). Live updates use SignalR.
- `ChoreMonkey.Gwt.Tests`: Given/When/Then specs for the rules, with no host or disk.
- `ChoreMonkey.IntegrationTests`: tests against the API.
- `ChoreMonkey.AppHost`: runs the API and web app together with .NET Aspire.

A push to `main` runs the specs and then deploys the API and the web app. Pull requests run the tests and the browser tests first.

## Run it

You need the .NET 10 SDK and Node 22.

Some packages the backend uses (`FileEventStore`, `ItsyBIT.Decisions`, `ItsyBIT.EventStore.Testing`) come from the author's GitHub Packages feed, not nuget.org. `nuget.config` reads a token from `GITHUB_TOKEN` (scope `read:packages`). Without access to those packages the .NET projects will not restore. The web app builds and its unit tests run without them.

API, on http://localhost:5536:

```bash
export GITHUB_TOKEN=<your token>
EVENTSTORE_PATH="$PWD/data" dotnet run --project ChoreMonkey.ApiService
```

Web app, on http://localhost:5173 (the API only accepts requests from known ports, this is one of them):

```bash
cd nestle-together
npm ci
VITE_API_URL=http://localhost:5536 npx vite --port 5173
```

## Test it

```bash
dotnet test ChoreMonkey.Gwt.Tests          # rules
dotnet test ChoreMonkey.IntegrationTests   # API
cd nestle-together
npm test                                   # web unit tests
npm run lint
npx playwright install chromium            # once
npm run test:e2e                           # browser tests, with the API running as above
```

For the browser tests, build and serve the web app the way they expect:

```bash
VITE_API_URL=http://localhost:5536 npm run build
E2E_BASE_URL=http://localhost:4173 npm run test:e2e
```
