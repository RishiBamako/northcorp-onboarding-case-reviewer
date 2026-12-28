# How to use the app (simple guide)

This app reviews fake ("synthetic") bank onboarding cases with four AI agents and
suggests **Approve**, **Reject** or **Refer to a human**. All data is fictional — never
enter real customer details.

## Tech stack at a glance

- **Language / platform:** Kotlin 2.4.21, Android (minSdk 26, compile/targetSdk 37)
- **UI:** Jetpack Compose, Material 3, Navigation Compose (type-safe routes)
- **Architecture:** MVVM + Clean Architecture, 11 Gradle modules
- **DI:** Hilt (Dagger) with KSP
- **Async / state:** Coroutines, Flow, StateFlow
- **Database:** Room 2.8 (SQLite) with exported schema
- **Settings:** DataStore (Preferences)
- **Networking:** Retrofit 2.11 + OkHttp 4.12 + interceptors
- **Serialization:** Kotlinx Serialization
- **AI:** deterministic Mock LLM provider (default) + optional OpenAI-compatible remote provider
- **Testing:** JUnit4, kotlinx-coroutines-test, OkHttp MockWebServer (40 tests)
- **Build:** Gradle 9.6.0, Android Gradle Plugin 9.5.1, JDK 17

Full details are in [README.md](README.md#1-tech-stack).

---

## 1. Install it on your phone

### Option A — download the ready APK from GitHub (easiest)

1. On your phone, open the repository's **Releases** page:
   <https://github.com/RishiBamako/northcorp-onboarding-case-reviewer/releases>
2. Download **`app-debug.apk`** from the latest release.
3. Open the downloaded file. If Android blocks it, allow **"Install unknown apps"** for
   your browser/file manager when asked.
4. Tap **Install**, then **Open**.

Requires Android 8.0 (API 26) or newer. This is a debug demo build (safe to install
alongside other apps; synthetic data only).

### Option B — build from source (for developers)

```bash
git clone https://github.com/RishiBamako/northcorp-onboarding-case-reviewer.git
cd northcorp-onboarding-case-reviewer
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or open the project folder in Android Studio and press **Run**.

> The app works fully offline with the built-in **Mock** AI provider. No API key is needed.

---

## 2. First launch

The app opens on the **Onboarding Case Reviewer** home screen with five sample cases
already loaded (Avery Sample, Blake Example, Casey Placeholder, Devon Synthetic, Ellis
Mockton).

---

## 3. Test the clean case (auto approval)

1. Tap **Avery Sample**.
2. On the Review tab, select **Exception only**.
3. Tap **Run review**.
4. You should see:
   - Status: **AUTO RESOLVED**
   - Recommendation: **APPROVE** (~95% confidence)
   - Action gate: **Committed by AUTO_POLICY**
   - Trace: all four agents **OK / PASS**
5. Tap **Show raw typed output** on any agent to see its structured JSON result.

---

## 4. Test human approval

1. Go back and open **Avery Sample** again.
2. Select **Human approval**.
3. Tap **Run review**.
4. Status becomes **AWAITING HUMAN**; action is **PROPOSED** (not committed yet).
5. Scroll to **Action gate**, optionally add a reason, and tap **Approve**, **Refer** or
   **Reject**.
6. Status becomes **HUMAN RESOLVED**, committed by **HUMAN**.
   - Choosing a different outcome than the agent's suggestion is recorded as an override.

---

## 5. Test the non-clean cases

Choose **Exception only** and run each one. None should auto-approve:

| Case | Expected recommendation | Result |
| --- | --- | --- |
| Blake Example (missing/unreadable docs) | **REFER** | Escalated to human |
| Casey Placeholder (identity mismatch + expired ID) | **REFER** | Escalated to human |
| Devon Synthetic (sanctions hard stop) | **REJECT** | Escalated to human |
| Ellis Mockton (medium risk) | **REFER** | Escalated to human |

Each shows an **ESCALATED** status and a **"Why human review is required"** box.

---

## 6. Test failure handling (retry / safe fallback)

1. From the home screen tap the **Settings** icon (top-right).
2. Under **Fault injection (demo)**, pick **Risk agent**.
3. Go back, open **Avery Sample**, choose **Exception only**, and tap **Run review**.
4. Expected:
   - Risk agent fails after 3 attempts (1 try + 2 retries)
   - Recommendation becomes **REFER**
   - Status **ESCALATED**
5. Repeat with **Recommendation agent** — it should use the safe fallback (`REFER`).
6. Set fault injection back to **None** when finished.

Fault injection shows how the app behaves when an AI agent fails: it retries, then fails
safely to manual review instead of approving.

---

## 7. Check the other tabs

- **Case data** — customer profile, identity, address, employment, documents, risk
  indicators.
- **Audit** — full append-only event list; tap **Show payload** on an event, or tap
  **Share audit JSON** to export the full run.

---

## 8. Create or import a case

- **Create case** (home screen): a synthetic example form is pre-filled. Tap
  **Save synthetic case** to open its review screen.
  - Tip: turn off "Selfie document provided" before saving to see a missing-document
    **REFER**.
- **Import JSON** (home screen): pick a `.json` case file (copy one from the repo's
  `sample-data/` folder to your phone). Imported cases must have `"isSynthetic": true`.

---

## 9. History and settings

- **History** icon (clock, top-right of home): every review run, newest first. Tap a run
  to reopen it.
- **Settings** icon (gear): default autonomy mode, LLM provider (keep **Mock** for
  offline demo), fault injection, reviewer name, and the pinned evaluation date
  (28 Dec 2026, which keeps the sample cases reproducible).

---

## 10. Optional: enable the real LLM provider

The default **Mock** provider is deterministic and needs no key. To use a real
OpenAI-compatible model:

1. Create a `.env` file in the project root (copy `.env.example`) and set:
   ```properties
   LLM_BASE_URL=https://api.openai.com/v1
   LLM_API_KEY=your-new-key
   LLM_MODEL=gpt-4o-mini
   ```
2. Rebuild: `./gradlew :app:assembleDebug` and reinstall.
3. In the app: **Settings → LLM provider → Remote**.

If the remote provider fails, the app retries, then falls back to the deterministic mock
and marks the result **DEGRADED**. Never commit `.env` or real keys.
