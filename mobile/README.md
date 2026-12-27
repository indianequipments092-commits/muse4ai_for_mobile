# Muse Team (1.0-clean)

A mobile app like Muse4AI: many Muse accounts as employees, one
employee as Master who plans, assigns work, and joins the final answer.

## What is new in 1.0-clean

- **Design 4 Clean White** is the default look. **Settings → Theme**
  lets you pick 1 Black Glass, 3 Royal Gold, 4 Clean White,
  5 Gradient, 9 Royal Purple, or 10 Future Holo. The choice is saved
  and the app changes at once.
- **All app text is English** (tabs: Team / Work / Approval / Settings).
  The final answer still comes in the language of your order.
- **No reconnect on every order.** Each employee's hidden gateway page
  is kept and reused (up to 3), so orders go straight through. A
  network problem no longer wrongly says "not signed in" — it says
  "Could not reach Muse. Try again." and retries once by itself.
  The word "connecting" is gone from the screen.
- **Tiny top bar** on the employee Muse page: only a small Back
  button and the name. The full page is for Muse and approval cards.
- Signed-in employees show **Open**, never Sign in.
- **Chat with Master** button in Team and Work opens the Master's
  Muse page so you can chat there directly.
- Approval list stays in one place; returning from an approval page
  re-checks only that employee, and approval states are saved.
- Sign-ins, employees, Master, roles, notes and history survive the
  update (same data keys and WebView profiles).

## How to use

1. **Team:** add employees (one Muse account each). Each employee has
   a separate sign-in; accounts never mix. The first employee uses the
   phone's default WebView profile, the rest get their own profile.
   If the phone WebView cannot do multi-profile, the app refuses to
   add a second employee instead of mixing accounts.
2. **Master:** open an employee and tap Make Master. Other signed-in
   employees are workers. Roles and notes can be saved per employee;
   the note joins every order automatically.
3. **Work → Order:** write a big order, pick Chat/Image/Video, tap
   Send to Master. The Master makes a plan; you confirm it, workers
   do their parts, and the Master joins the final answer on top.
   You can also send to one employee or to all. Files up to 2 MB can
   be attached (More options).
4. **Work → Batch:** one order per line (max 100), check the list,
   pick who gets them, start. Pause, stop, and retry failed orders.
5. **Work → Library:** past work with search, type filter, stars,
   task page, follow-up and Run again.
6. **Approval:** all employees in one list. Check approvals, then
   Open page and tap Allow yourself on the employee's Muse page.
   The app cannot tap Allow for you.
7. **Employee page:** Identity (role/handle/note), real Muse profile
   files (Identity/Soul/Memory/Skills, read and save with read-back
   check), backup ZIP export/import (never contains sign-in or
   password), pause/resume, remove.
8. **Settings:** theme picker, update check, notifications on/off,
   guide, clear history.

The app never asks for or stores passwords. Sign-in happens only on
Muse's own page inside the employee's WebView profile.

## Automatic update

On open and from Settings → Check for updates, the app reads
`mobile/version.json` in this repo. A newer version downloads the APK
from the GitHub Release asset `app-debug.apk`
(`releases/latest/download/app-debug.apk`) and opens the installer.
Updates install over the old app; sign-ins and employees stay. A fixed
debug signing key (`app/debug-keystore.p12.b64`, test only, not a real
release key) makes this possible.

## How it works

The desktop app runs its gateway client inside a light same-origin
page (`https://muse.ai/robots.txt`,
`desktop/src/page/gatewayPage.ts`) with the signed-in session cookies,
does the Noise handshake, sends via `/chat/stream` and reads replies
via `/chat/history`. The mobile app reuses the same code: GitHub
Actions bundles `desktop/src/page/gatewayPage.ts` with esbuild into
`app/src/main/assets/gateway.js` at build time (so `gateway.js` is not
in the repo) and runs it in each employee's hidden profile WebView on
the same robots.txt page. Gateway pages are cached per employee and
reused between orders.

Sessions and cookies stay only in the phone's WebView profiles. No
password, cookie or token goes into code, logs or GitHub. Employee
names and chat session ids are saved only on the phone.

## Get the APK

Open the newest green "Build mobile APK" run in the repo's Actions
tab, download the `muse4ai-mobile-test-apk` artifact, unzip, and
install `app-debug.apk`. No PC needed. After the first install,
updates come through the app itself.

## Notes

- Use only your own accounts.
- The gateway handshake needs WebCrypto X25519 (new Android WebView,
  Chrome 133+). Multi-profile also needs a new WebView; without it a
  second employee will not be added and the app says why.
- If Muse's site blocks sign-in in a WebView, the app will not bypass
  it; the error is shown on screen.
- This uses Muse's private, undocumented service; if Muse changes
  it, this can break like the desktop app. Following Muse's terms is
  the user's responsibility.
