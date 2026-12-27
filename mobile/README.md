# Muse4AI Mobile (0.8-minimal: Design 7 Minimal Saada look)

Phone par Muse4AI jaisa app, step by step ban raha hai.
Step 1 (ek account, test message) phone par pass ho chuka hai.
Step 2 me employee layer hai:

- **Employee list:** naam dekar employee jodo (jese MH12, Scriptwriter),
  tap karke chuno, naam badlo, hatao (pehle confirm puchega).
- **Har employee ka alag sign-in:** pehla employee ("Pehla account")
  phone ke default WebView profile par hai, taaki step-1 wala login
  wahi rahe. Baaki har employee ka apna alag WebView profile hai
  (androidx.webkit multi-profile) — cookies/session bilkul alag,
  account mix nahi hote. Agar phone ka WebView multi-profile nahi
  deta, app dusra employee jodne se saaf mana kar dega; WebView
  update karna hoga.
- **Sign-in:** employee chuno → "Sign-in karo" → Muse poori screen par
  khulega (upar employee ka naam aur "Sign-in ho gaya, wapas jao" button
  rahega), uske apne account se login karo, chat wala page aane par
  "Sign-in ho gaya, wapas jao" dabao. Phir "Login check" se pakka kar lo.
  App password kabhi nahi maangta, kabhi store nahi karta.
- **Order bhejna:** order likho → "Is employee ko bhejo" sirf chune hue
  ko, "Sabko bhejo" sab login wale employee ko ek-ek karke. Har ek ka
  progress aur jawab naam ke saath dikhta hai. Ek fail ho to baaki
  rukte nahi. Agla order usi chat me jata hai; "Nayi chat" dabane par
  nayi chat shuru hogi.
- Order bhejne wala WebView chhupa rehta hai, robots wala lamba text
  ab screen par nahi dikhta.

- **Automatic update:** app khulte hi aur "Update check karo" button se
  repo ke `mobile/version.json` se naya version check hota hai. Naya
  mile to ek tap me APK download hokar install wala page khul jata hai.
  Pehli baar phone install ki ijazat maang sakta hai; app Hinglish me
  samjha kar Settings tak le jata hai. Update purane ke upar lagta hai,
  login aur employee bache rehte hain. APK GitHub Release ke
  `app-debug.apk` asset se aata hai
  (`releases/latest/download/app-debug.apk`); release na mile to app
  saaf error deta hai, crash nahi hota.

## Step 3: Master wala

- **Master chuno:** list se employee chuno → "Chune hue ko Master
  banao". Master ke naam ke aage ★ MASTER dikhega. Baaki sab login
  wale employee worker hain. Har employee ko role bhi de sakte ho
  (jese Scriptwriter, Researcher): employee chuno, role wale dabbe me
  likho, "Role lagao" dabao. Master aur role phone par save rehte hain.
- **Master ko order do:** bada order likho → "Master ko order do".
  App master ko order + workers ki list (naam + role) bhejta hai aur
  master sirf JSON plan deta hai: kis worker ko kya chhota kaam.
- **Plan preview:** plan screen par dikhta hai — kis ko kya kaam
  milega. "Plan pakka, kaam baanto" dabane par hi subtask jate hain;
  "Plan radd karo" se plan khatm, kuch nahi jata. Agar master ka plan
  samajh na aaye (sahi JSON na mile), app master ka bheja hua text
  dikha kar saaf batata hai aur "Sabko wahi order bhejo" wala fallback
  deta hai.
- **Kaam aur final jawab:** subtask ek-ek karke workers ko jate hain,
  progress aur jawab naam ke saath dikhta hai; ek fail ho to baaki
  chalte rehte hain. Sab jawab master ko wapas jate hain aur master
  final jawab jod kar deta hai — final jawab sabse upar, neeche har
  worker ka jawab. "Final jawab copy karo" se sirf final jawab copy
  hota hai.
- **Roko:** kaam chal raha ho to "Roko" dabane se line me khade kaam
  ruk jate hain. Jo order bhej diya gaya woh wapas nahi hota; uska
  jawab aakar flow rukta hai.
- Purana direct mode ("Is employee ko bhejo" / "Sabko bhejo") waisa
  hi hai. Master ke liye koi API key ya bahari AI service nahi hai —
  master bhi ek signed-in Muse account hi hai.

## Step 4: Approval list, history, note, file

- **Approval list:** sab employee ek jagah list me dikhte hain.
  "Approval check karo" har login wale employee ki aakhri chat ka
  haal check karta hai (choice/approval ruka lagta hai, kaam chal raha
  hai, ya jawab pura hai). Sach ye hai: gateway se pakka approval
  card hai ya nahi, ye pata nahi chalta — app jo signal sach me milta
  hai wahi dikhata hai. Pakka dekhne ke liye employee ke aage
  "Page kholo, Allow karo" dabao: usi employee ka Muse page uske
  apne profile me poori screen par khulega, wahi Allow karo, phir
  "Wapas jao" dabao — list khud dobara check ho jayegi. Allow wala
  tap hamesha tumhara rahega; master ya koi employee dusre ke liye
  Allow nahi kar sakta.
- **Purane kaam (history):** har direct order aur master run phone
  par save hota hai — time, kis ko gaya, order, status (chal raha /
  pura / ruka / fail) aur final jawab. List me tap karke purana final
  jawab dekho aur copy karo. "History saaf karo" confirm ke baad sab
  hata deta hai. App band karke kholne par history bachi rehti hai.
- **Employee note (yaad):** employee chuno, note wale dabbe me likho
  (jese "hamesha Hindi me jawab do"), "Note lagao" dabao. Us employee
  ko jane wale har order/subtask ke saath note hidayat bankar khud
  jud jayegi. Note khali karke lagane se note hat jati hai.
- **File jodna:** "File jodo" se phone se .txt, .md, .csv, .json,
  .pdf ya image (1 MB tak) chuno — file sach me attachment bankar
  agle order ke saath jati hai (gateway ka inline file item).
  Master ko order doge to file master ko jayegi; "Sabko bhejo" par
  har employee ko jayegi. File ek order ke baad khud hat jati hai.
- **Final share/save:** "Final share karo" se final jawab share
  sheet se bhejo, "Final .txt save karo" se phone me .txt file
  save karo.


## Step 5: Muse4AI jaisa UI (tab, employee page, task page)

Ek lambi screen ki jagah ab Muse4AI ke sidebar jaisa neeche tab wala
UI hai — **Team, Kaam, Approval, Settings**, har tab apni screen.
Update par purana data (employee, login, master, role, note, history)
bilkul bacha rehta hai; data save karne ka tareeka nahi badla.

- **Team tab:** employee card list (naam, ★ MASTER, role, login haal,
  note hai/nahi). Card tap karne par **employee page** khulta hai:
  sign-in, login check, master banao, role, note, naam badlo, nayi
  chat, hatao, aur wahi se order bhejne Kaam tab par jao. Naya
  employee yahi judta hai.
- **Kaam tab:** order dabba, file jodo, Master ko / is employee ko /
  sabko order, plan preview-confirm, Roko, jawab aur copy/share/save.
  Choice aaye to option button yahi dikhte hain; dabane par wohi jawab
  employee ko usi chat me jata hai. Neeche purane kaam ki list hai.
- **Task page:** purane kaam par tap karne se khulta hai — kaam ka
  code (K-1234 jaisa), time, kis ko gaya, status, order, final jawab,
  choice button, follow-up dabba (usi employee/master ki purani chat
  me jata hai; chat na ho to saaf error), **Phir chalao** (wahi order
  dobara usi tareeke se), final copy/share.
- **Approval tab:** step-4 wali approval list ab apni screen par.
  Tab par ruke hue approval ki ginati bhi dikhti hai (last check se).
  Kaam chalte time Kaam tab par ● nishan dikhta hai.
- **Settings tab:** version, update check, history saaf karo,
  istemal ki madad aur app ke baare me jaankari.
- Sign-in pehle ki tarah poori screen par khulta hai.


## Kaise kaam karta hai

Desktop app Muse se screen padh kar baat nahi karta. Woh
`https://muse.ai/robots.txt` wali halki same-origin page ke andar apna
gateway client chalata hai (`desktop/src/page/gatewayPage.ts`), jo signed-in
session ke cookies ke saath token leta hai, `wss://hatch.metaaivm.com/v1/noise`
par Noise XX handshake karta hai, phir `/chat/stream` se message bhejta hai
aur `/chat/history` se jawab padhta hai.

Mobile app wahi code reuse karta hai: GitHub Actions build ke time
`desktop/src/page/gatewayPage.ts` ko esbuild se bundle karke
`app/src/main/assets/gateway.js` banata hai, aur app use har employee ke
profile wale chhupe WebView ke andar usi robots.txt page par chalata hai.
Isliye `gateway.js` repo me nahi hai — woh har build me desktop code se
taaza banta hai.

Session/cookies sirf phone ke WebView profiles me rehte hain. Code, log
ya GitHub me koi password, cookie ya token nahi jata. Employee ke naam
aur chat session id phone ke andar hi save hote hain.

## APK kahan se milega, update kaise hoga

GitHub par repo ke **Actions** tab me "Build mobile APK" ka sabse naya
green run kholo, neeche **Artifacts** me `muse4ai-mobile-test-apk`
download karo, zip kholo, andar `app-debug.apk` phone me install karo.
PC ki zaroorat nahi.

Signing ki sachai: GitHub Actions ka har runner apni nayi debug key
banata hai, isliye step-1 wala APK aur step-2 wala APK alag key se sign
hain. **Step-2 pehli baar lagate time purana app uninstall karna pad
sakta hai, aur tab login dobara karna hoga.** Uske baad ke updates ke
liye app me ek fixed debug key jod di hai (`app/debug-keystore.p12.b64`,
sirf test ke liye hai, asal release key nahi), taaki aage ke APK purane
ke upar install ho jayein aur login na ude.

## Dhyaan rakhna

- Sirf apne account use karo.
- Gateway handshake ko WebCrypto X25519 chahiye, jo naye Android WebView
  (Chrome 133+) me milta hai. Purane WebView par connect fail hoga aur app
  wajah screen par dikhayega.
- Multi-profile ke liye bhi naya WebView chahiye. Na ho to app dusra
  employee nahi jodega aur wajah saaf batayega.
- Muse ki site WebView me sign-in roke to app bypass nahi karega; jo error
  aaye wohi screen par dikhega.
- Ye Muse ki private, bina-document wali service hai; Muse use badle to
  desktop ki tarah ye bhi toot sakta hai. Muse ki shartein manna user ki
  zimmedari hai.


## 0.8-minimal: Design 7 Minimal Saada

User ne 10 HTML design me se number 7 "Minimal Saada" chuna, wahi look
asal app me lagaya: saaf halka background, safed card patli border ke
saath, ek shaant hara accent rang, bade saaf akshar, vector icon
(Team/Kaam/Approval/Settings tab, master star, file, copy, share,
roko), tab bar safed upar patli line ke saath. Sirf look badla hai —
sab kaam, login, employee, master, role, note aur history waisi hi
bache rehte hain.
