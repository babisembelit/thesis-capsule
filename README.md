# Thesis Capsule

Say why you're buying a token, seal it with your wallet, and let CoinGecko's data tell you later whether you were right.

A native Android app for the Solana Seeker. It runs on **Solana devnet**. It does not buy or sell anything and gives no advice.

**[Download the APK](https://github.com/babisembelit/thesis-capsule/releases/latest)** for Android 8 or newer. You also need a Solana wallet app with Mobile Wallet Adapter, such as Seeker Wallet, Jupiter or Solflare. Our server pays the devnet fee, so you need no SOL.

| Say why | Seal it | Open it | See it on your home screen |
|---|---|---|---|
| <img src="docs/screenshots/1-make.png" width="200" alt="Making a capsule: a voice recording and the opening date"> | <img src="docs/screenshots/2-sealed.png" width="200" alt="A sealed capsule: a red wax seal on an envelope, 29 days left"> | <img src="docs/screenshots/3-opened.png" width="200" alt="The opened sample capsule: one claim right, one claim wrong"> | <img src="docs/screenshots/4-home-or-widget.png" width="200" alt="The widget: the claim, the price change and a bar with the days left"> |

The screenshots are from an emulator with test capsules. The recording in the first is a computer voice, the opened capsule is the app's own sample, and the capsule on the widget has its dates changed to show the bar.

## What it does

1. **Pick a token.** Search by name, symbol or Solana address. Your wallet can be empty.
2. **Say your reason.** Record up to 30 seconds, or type it.
3. **Add claims that can be checked**, such as "Price rises at least 10%". Pick them from a list, or let AI find them in your note. You approve each one.
4. **Choose when it opens.** Your phone reminds you.
5. **Seal it.** Your wallet signs a fingerprint of the capsule, and it goes on Solana devnet.
6. **Open it.** Hear yourself again next to the numbers from then and now. Each claim is marked right, wrong, not due yet or can't check.
7. **Look back.** The archive shows how often your claims came true. A home-screen widget shows the capsule that opens next.

The app includes a sample capsule, so you can see an opening without waiting. It is labelled as a sample: we wrote it later, its numbers are CoinGecko's real ones, and it was never sealed on Solana.

## How CoinGecko API is used

CoinGecko is the judge. Without its data, a capsule would only be a voice note. It has four roles:

1. **Finding the token** you have a reason for, by name, symbol or Solana address.
2. **Recording the starting point.** Price, market cap, 7-day average volume and pool size are sealed into the capsule with your reason.
3. **Deciding who was right.** When a claim is due, CoinGecko's numbers for that time mark it right or wrong.
4. **Following along.** The widget shows how the price has moved since you sealed.

| Endpoint | Used for |
|---|---|
| `/search` | Finding a token by name or symbol |
| `/coins/solana/contract/{address}` | Finding a token by its Solana address |
| `/coins/{id}` | Name, picture, rank and Solana address |
| `/coins/{id}/market_chart` | Today's price and market cap, and the 7-day average volume |
| `/coins/{id}/market_chart/range` | The numbers at the due date, to mark a claim |
| `/onchain/networks/solana/tokens/{address}` | Pool size on Solana (`total_reserve_in_usd`) |
| `/simple/price` | The price on the widget |

- **Fixed rules mark the claims, never AI.** Price and market cap use the last point at or before the due time. Volume uses a 7-day average on both sides, because one day is too noisy.
- **Missing data is never guessed.** The claim says "can't check".
- **Pool size has no history in the data we use**, so it is read shortly after the due time, or when the capsule is opened.
- **The API key stays on our server.** The app only talks to the server, which caches answers and limits daily calls.

The marking rules are in [`Claim.kt`](app/src/main/java/com/thesis_capsule/capsule/Claim.kt) and [`market.ts`](server/src/market.ts).

## How Solana Mobile is used

- **Seeker Connect** opens the Seeker's own wallet with one tap. **Mobile Wallet Adapter** also connects other wallet apps on the phone. We sealed capsules on a Seeker with Seeker Wallet, Jupiter and Solflare.
- **The seal is a memo transaction on devnet.** It holds only `thesis-capsule:v1:` and a SHA-256 fingerprint. Your note, voice and claims are not in it. The fingerprint includes a random secret that stays on your phone, so nobody can guess your note from it.
- **You sign, our server pays the fee.** The wallet signs first. The server then checks that the transaction holds only that memo, and at most a small priority fee, before it adds its own signature and sends it.
- **Opening a capsule checks the seal.** If anything in the capsule changed after sealing, the fingerprint no longer matches the one on Solana, and the app says so.

```mermaid
sequenceDiagram
    participant App
    participant Server as Server (Cloudflare Worker)
    participant Wallet
    participant Solana as Solana devnet
    App->>Server: fingerprint and wallet address
    Server->>App: unsigned memo transaction
    App->>Wallet: please sign
    Wallet->>App: signed by you
    App->>Server: signed transaction
    Server->>Server: checks it, signs as fee payer
    Server->>Solana: sends it
```

## Tech stack

| Part | Built with |
|---|---|
| Android app | Kotlin, Jetpack Compose and Material 3. Android 8.0 or newer |
| Wallet | Seeker Connect and Mobile Wallet Adapter |
| Widget and reminders | Jetpack Glance, WorkManager and AlarmManager |
| Network and pictures | OkHttp, Kotlin Serialization and Coil |
| Server | TypeScript on Cloudflare Workers, with a Durable Object for caching and daily limits |
| Blockchain | Solana devnet, the Memo program and `@solana/kit` |
| Market data | CoinGecko API |
| AI, only to suggest claims | Cloudflare Workers AI: Whisper for speech to text, and Llama 3.3 70B to find claims |
| Tests | JUnit and Vitest |

## Your data

- Capsules, notes and recordings are saved only on your phone. There is no account and no backup: if you lose the phone, you lose them.
- If you turn on "Find claims with AI", the recording or note goes through our server to Cloudflare Workers AI each time you ask for claims. Our server keeps no copy.
- Usage limits are counted per network address, stored only as a hash that changes every day.

## Set it up

You need Android Studio or the Android SDK, JDK 21, Node.js 22 or newer, the [Solana CLI](https://solana.com/docs/intro/installation), a [Cloudflare](https://dash.cloudflare.com/sign-up) account (the free plan is enough) and a [CoinGecko API key](https://www.coingecko.com/en/api/pricing).

### 1. Start the server

```bash
cd server
npm install
./setup-local.sh               # devnet RPC URL, and a new devnet fee-payer wallet
./setup-local.sh --coingecko   # your CoinGecko key
npm run dev
```

The script writes the settings to `server/.dev.vars`, which git ignores. [`server/.env.example`](server/.env.example) lists them if you prefer to fill them in yourself.

The fee payer needs a little devnet SOL. Get some for free at [faucet.solana.com](https://faucet.solana.com), using the address that the script prints.

Finding claims with AI runs on Cloudflare even during local development, so Wrangler may ask you to log in.

To use a devnet URL from another provider later, run `./setup-local.sh --rpc`.

### 2. Run the app

Connect an Android phone with USB debugging on and a Solana wallet installed. Other wallets may need devnet turned on in their settings.

```bash
adb reverse tcp:8787 tcp:8787   # lets the phone reach the server on your computer
./gradlew installDebug
```

### 3. Put the server online (optional)

This uploads the server together with the settings from `.dev.vars`, which Cloudflare stores as secrets:

```bash
cd server
npx wrangler deploy --secrets-file .dev.vars
```

Wrangler prints the server's address. Use it as the release `SERVER_URL` in [`app/build.gradle.kts`](app/build.gradle.kts).

### 4. Build a signed APK (optional)

Make your own signing key once. It is kept in `~/.thesis-capsule`, outside this repo:

```bash
./app/setup-signing.sh
./gradlew assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`. Without a key, the build still works but the APK is unsigned.

### Tests

```bash
./gradlew testDebugUnitTest
cd server && npm test && npm run typecheck
```

## Project layout

| Folder | What is in it |
|---|---|
| `app/` | The Android app: Kotlin and Jetpack Compose |
| `app/src/main/java/com/thesis_capsule/capsule/` | Making, sealing, opening and marking capsules |
| `server/` | The Cloudflare Worker: CoinGecko, devnet seals and AI claims |
| `server/eval/` | Test notes that check how well the AI finds claims |

Built from Solana Mobile's [`kotlin-compose-minimal`](https://github.com/solana-mobile/templates/tree/main/mobile/kotlin-compose-minimal) template.

Data by [CoinGecko](https://www.coingecko.com).
