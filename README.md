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

## Android app

A small app for the family's phones, in [`android/`](android/): the site in a window, and home-screen widgets. The first is for a child, with today's chores. It is not on Google Play. You build it yourself and sideload it. See [Build the Android app](#build-the-android-app).

- Tap a chore to mark it done. Undo is there for five seconds, and nothing is recorded if you use it.
- Missed chores are shown in red. Tapping one opens the app, where you say whether it was done.
- Bonus chores are left to the app, since they add money.
- Without internet the chore stays to do and says so.
- The widget catches up when you tap, when the app is opened or closed, and about every 30 minutes.

### The Family and Payslip widgets

**Family** is for parents: one box per member with chores (how many are done, "all done", or how many were missed), and the ten latest things done, with the time or day. Nothing is ticked from it; a tap opens the app. It shows for whoever signed in with the parents' PIN. That is only about what to show: the addresses it reads ask for no PIN.

**Payslip** shows nothing but the payday until it is tapped. It then fetches the pay period so far and shows it for 15 seconds; another tap hides it at once. A child sees their own pay only. A parent sees everybody who has pay, and the sum. No amount is saved on the phone. Should Android stop the app while amounts are up, an alarm hides them, usually within half a minute. A force stop cancels that alarm, and then they can stay until the app or the widget is used again.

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
- `android`: the Android app and widget (Kotlin, Jetpack Glance).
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

## Build the Android app

The app bundles the Baloo 2 and Nunito fonts, both under the SIL Open Font License.

You need JDK 17 and the Android SDK (`ANDROID_HOME`). Android 8 or newer on the phone.

```bash
cd android
./gradlew testDebugUnitTest   # the widget's rules
./gradlew assembleDebug       # app/build/outputs/apk/debug/
```

The debug build installs beside the real one and can be pointed at a locally run site and API, `10.0.2.2` being the emulator's name for your computer (the only address it may reach without https):

```bash
./gradlew assembleDebug -PsiteUrl=http://10.0.2.2:4173 -PapiUrl=http://10.0.2.2:5536
```

The API only accepts browser requests from known addresses, so for the site to work in the emulator, serve it and `/api` from one address through a small proxy.

A release build needs a signing key of your own, given as environment variables or in `android/keystore.properties` (ignored by git): `UPLOAD_KEYSTORE_PATH`, `UPLOAD_KEYSTORE_PASSWORD`, `UPLOAD_KEY_ALIAS`, `UPLOAD_KEY_PASSWORD`.

```bash
./gradlew assembleRelease -PversionCode=5 -PversionName=1.3   # app/build/outputs/apk/release/
```

Copy the APK to the phone and open it, or run `adb install -r app-release.apk`. Android asks you to allow installing from that source. To update, build with a higher `versionCode` and the same key; the phone keeps its data. Then hold a finger on the home screen, choose Widgets, and add ChoreMonkey.

### The reminder

Once somebody has signed in, the app asks if they want a reminder. It is one notification a day, 16:00 unless changed, with the chores that are due today and not done: daily ones, named-day ones on their days, and weekly ones on Sunday (the week runs Monday to Sunday, in UTC). Bonus, paused and missed chores are left out, and so are "every N days" and one-time chores, whose day the API does not give. Time, sound and on/off are under "Reminders" in the profile dialog or the launcher shortcut. The alarm is inexact, so it can come some minutes late; a phone that was off shows it only within 3 hours.

For family links (`/h/your-family`) to open in the app without asking, the site's `/.well-known/assetlinks.json` must list the fingerprint of the key that signed the APK. With your own key, change `nestle-together/public/.well-known/assetlinks.json`.
