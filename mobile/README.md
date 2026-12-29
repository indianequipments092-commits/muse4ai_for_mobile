# Muse Team (1.18-mh-attach)

A mobile app like Muse4AI with three roles:

- **BOSS (Gemini):** only the brain — plan, order, check. No ffmpeg,
  no tools; the Boss cannot make, edit, render or join files.
- **WORKERS (Muse accounts):** make raw parts (script, voice, image,
  scene, frames).
- **MANAGER (one Muse account you choose):** has the tools
  (ffmpeg, render, edit). All raw parts go to the Manager, who
  edits/renders/joins them into **one final file**.

Workflow: tell the Boss your work in Boss chat, Boss makes a plan
(worker raw parts + a separate Manager final-assembly step), you
confirm, workers make raw parts, the Manager makes one final file,
and the Boss checks it and gives the final answer/account in the
same chat.

## What is new in 1.18-mh-attach

- **Document attach in every MH Muse account:** the employee
  Muse page (Sign-in / Open / Approval) now has a working file
  chooser, so Muse's own + button in the chat opens the phone
  document picker and the chosen document attaches to that MH's
  chat. A native **+ Attach** button at the top of every MH page
  opens the same attach. Cancelling the picker no longer leaves
  the + button dead, and picker errors show on screen.
  (Before this, the WebView had no file-chooser handler, so
  documents could not attach in any MH account.)

## What is new in 1.16-reliable

- **Worker message reliable:** before sending, the app checks
  sign-in/connect for every worker. The plan card clearly shows a
  worker who is not signed in or paused, with an Open button.
- If a message does not go, the app retries by itself (3 tries,
  2 for a big file) and says so in chat. "Sent" is only said when
  the order is seen in the worker's Muse chat history — never on
  enqueue alone, and an old reply is never taken as the new reply.
- Unsent messages are saved on the phone: if the app closes, they
  send by themselves when it opens again. An order that already
  reached Muse is never auto-resent (no duplicate work); it waits
  for the "Phir bhejo" button with the exact reason shown.
- One worker failing does not stop the others. The Manager gets
  final assembly only when every raw part has arrived; otherwise
  whose part is missing is shown clearly.

## What was new in 1.9-color

- Muse page (Sign-in, Open, Approval) opens in its real colours:
  algorithmic darkening and force dark are off for every WebView, so
  the phone/app Dark theme no longer makes it black and white.

## What was new in 1.8-fast-bg

- **Stop is instant:** tapping Stop cancels the Gemini call and the
  worker wait at once, clears the queue and frees the chat. An order
  already sent to a worker cannot come back, and the app says so.
- **Background work:** worker work runs behind the Boss chat. You can
  keep talking to the Boss while it runs; a progress strip below the
  chat always shows what is happening and whose reply is waiting.
  The final answer lands in the same chat with a notification.
- **Fast worker replies:** all workers run together (up to 3 at
  once, one job per employee) instead of one by one, and the reply
  check starts at once, then every 0.7s / 1.2s / 2s, so each reply
  shows as soon as it comes.
- **Boss talks like MH11:** bro-wali Hinglish, short and clear,
  problems told at once, progress told without being asked, never
  lies, sorry and fix on a mistake, quality first. The Boss is still
  Gemini and never claims to be MH11.

## What was new in 1.7-boss-sach

- Boss never lies: "message both workers" / "talk to them" makes a plan
  card. "Sent" is only said after you tap "Send plan to workers" and the
  real order goes. Each worker reply shows in Boss chat with a waiting
  checklist (who replied, who is still waiting, failure reason).
- Boss has full teaching in its prompt: what it does (plan, split work,
  check, account), what it never does (no ffmpeg/render/file making, no
  false "sent", no invented worker replies, cannot tap Allow, never asks
  for keys/passwords). Guide lists the same for the user.
- Three-dot chat menu: new chat, history, search, folders
  (Work/Scripts/Ideas), pin, archive/restore, rename, share, export .txt,
  delete, Best/Fast model, API Keys status, clear all. Old chat stays as
  Main chat.

## What was new in 1.6-fast-keys

- **Fast Boss replies:** normal chat ("hi", a short question) uses
  the fastest model first with a short prompt, typing dots show at
  once, and the reply streams in pieces so the wait feels small.
  The key that worked last time is tried first, timeouts are short,
  and a slow model/key is skipped quickly. Big work and plans still
  use the best model first.
- **Real key test:** Test asks Gemini for an actual reply. Every
  slot shows **Ready / Wrong key / Limit finished / Model not
  available** with the exact Gemini reason. Spaces/newlines in a
  pasted key are cleaned automatically. A wrong or limited key
  never blocks Boss chat — the app moves to the next working key.

## What was new in 1.5-chat

- **Boss chat Style 1 "Claude Cream":** warm cream chat, your message
  in a small soft bubble on the right, Boss replies as clean text on
  the left with a crown avatar, balanced top bar (small back icon,
  crown + BOSS in the middle, small clear icon), one round composer
  pill with attach and send inside, small stop icon only while work
  runs, small file chip, typing dots, elegant plan card, worker and
  Manager progress as a small checklist, errors as a small inline
  note (never a big bubble), final answer with copy/share icons.
  Dark theme keeps the same chat in deep warm colours.
- **Limit fix:** a Gemini 429 is no longer treated as a full-day
  limit unless Gemini itself says per-day; per-minute limits switch
  to the next best model/key and can work again shortly. Old wrong
  limit/wrong-key marks from earlier versions are cleared once
  (keys themselves stay). The exact Gemini reason shows in chat.

## What was new in 1.4-boss-fix (includes 1.3)

- **Boss chat fix:** Gemini request format fixed for the new
  models, exact Gemini error shows in chat (never silent),
  "Boss is typing..." while waiting, normal chat gets a direct reply.

- **Earlier Minimal look is back:** light background, white cards,
  green accent. **Theme means only Light / Dark** in Settings;
  all colour themes are removed. Your Light/Dark choice is saved.

- **BOSS card at the top of Team** (premium crown icon): status
  Ready/No key, model name, and how many of the 10 keys are ready.
  Tap it to open **Boss chat**: write work, attach a file (up to
  100 MB; big files go in pieces with progress, Boss gets name/size/
  type and the zip list, the real file goes with the plan to workers),
  Boss replies with a plan, tap **Send plan to workers** or Cancel.
  Worker progress shows in the chat, then the Boss joins the final
  answer in the same chat with Copy/Share. Normal questions get a
  direct Boss answer, no forced plan. Boss chat history is saved.
  A Stop button stops queued work.
- **Settings → API Keys**: one big button opens a separate screen
  with **10 Gemini API key slots** (add one key from each mail).
  Add/Paste, Edit, Test and Remove per slot; keys show masked with
  status Ready / Limit finished / Not added. Keys are stored only
  on the phone, encrypted with the Android Keystore, and never go
  into logs, chat or backups. Get a free key from Google AI Studio
  (aistudio.google.com). **Never send a key in chat.**
- **Auto switch:** the best model runs first
  (gemini-3.8-flash, then 3.6-flash, 3.5-flash-lite,
  3.1-flash-lite, then 2.5-flash / 2.5-flash-lite). If a model is
  missing or its limit finishes (429), the app tries the next best
  model; if a key's limit finishes, it tries the next ready key.
  A wrong key is marked and skipped. If everything is finished:
  "All keys reached today's limit. Try tomorrow or add another key."
  The chat status shows which model and key number ran — never the key.
- **Work tab is only the task list** (running/done/failed, tap for
  detail). The old order buttons are gone; new work starts in Boss
  chat. Batch and Library live in closed sections.
- **Premium vector icons everywhere** (Boss crown, tabs, API key,
  theme, attach, send, back, check, warning, add, open, file) in one
  style; no emoji or text-symbol icons.
- Everything from 1.0-clean stays: connect cache/reuse with no
  "connecting" wording, no wrong signed-out, all-English UI, tiny
  Back bar, Open (never Sign in) for signed-in workers, design 4
  Minimal look, Light/Dark only in Settings
  (1/3/4/5/9/10), approval list in one place with Open to Allow,
  notifications, worker profile/backup/pause/handle in grouped
  sections. Sign-ins, employees, theme and history survive the
  update (same data keys and WebView profiles).

## How to use

1. **Add a key:** Settings → API Keys → Add/Paste key. A free key
   comes from Google AI Studio. Never send a key in chat.
2. **Workers:** Team → Add worker (one Muse account each, separate
   sign-ins, accounts never mix), then sign them in. Signed-in
   workers show **Open**; not signed in shows **Sign in**.
3. **Choose a Manager:** Team → tap a worker → **Make Manager**
   (Manager badge shows on the card; only one Manager). File work
   will not start until a ready Manager is chosen.
4. **Workflow:** tap BOSS, tell the Boss your work (attach a file
   if needed), Boss makes a plan with a separate MANAGER step, tap
   **Send plan to workers**, workers make raw parts, raw parts go
   to the Manager ("edit/render all these parts and make one final
   file"), then the Boss checks and gives the final answer.
5. **Work:** the task list only — tap any work for detail,
   follow-up or Run again. Batch (one order per line, max 100) and
   Library (search/filter/star) are in closed sections.
6. **Approval:** all workers in one list. Check approvals, then
   Open page and tap Allow yourself on the worker's Muse page.
   The app cannot tap Allow for you.
7. **Worker page:** Identity (role/handle/note), real Muse profile
   files (Identity/Soul/Memory/Skills, read and save with read-back
   check), backup ZIP export/import (never contains sign-in,
   password or API keys), pause/resume, remove.
8. **Settings:** API Keys, Light/Dark theme, update check, guide,
   notifications and clear history in More.

The app never asks for or stores passwords. Sign-in happens only on
Muse's own page inside the worker's WebView profile.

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

Boss calls go directly from the phone to the Gemini API
(generateContent) with the key in a header, never in a URL or log.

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
