# Muse4AI Mobile Test (pehla chhota test)

Sirf itna test hota hai is app se:

1. App ke WebView me Muse ki apni site khulti hai, user khud sign-in karta hai.
   App password kabhi nahi maangta, kabhi store nahi karta.
2. "Test message bhejo" dabane par app ek test message
   ("Hello, sirf test hai. Ek line me jawab do.") bhejta hai aur Muse ka
   jawab screen par dikhata hai.

Master AI / bahut saare employee account abhi nahi hain. Ye test pass ho,
tab woh hissa banega.

## Kaise kaam karta hai

Desktop app Muse se screen padh kar baat nahi karta. Woh
`https://muse.ai/robots.txt` wali halki same-origin page ke andar apna
gateway client chalata hai (`desktop/src/page/gatewayPage.ts`), jo signed-in
session ke cookies ke saath token leta hai, `wss://hatch.metaaivm.com/v1/noise`
par Noise XX handshake karta hai, phir `/chat/stream` se message bhejta hai
aur `/chat/history` se jawab padhta hai.

Mobile app wahi code reuse karta hai: GitHub Actions build ke time
`desktop/src/page/gatewayPage.ts` ko esbuild se bundle karke
`app/src/main/assets/gateway.js` banata hai, aur app use WebView ke andar
usi robots.txt page par chalata hai. Isliye `gateway.js` repo me nahi hai —
woh har build me desktop code se taaza banta hai.

Session/cookies sirf phone ke WebView me rehte hain. Code, log ya GitHub me
koi password, cookie ya token nahi jata.

## APK kahan se milega

GitHub par repo ke **Actions** tab me "Build mobile APK" run kholo, neeche
**Artifacts** me `muse4ai-mobile-test-apk` download karo, zip kholo, andar
`app-debug.apk` phone me install karo. PC ki zaroorat nahi.

## Dhyaan rakhna

- Sirf apna account use karo, test ke liye alag account behtar hai.
- Gateway handshake ko WebCrypto X25519 chahiye, jo naye Android WebView
  (Chrome 133+) me milta hai. Purane WebView par connect fail hoga aur app
  wajah screen par dikhayega.
- Muse ki site WebView me sign-in roke to app bypass nahi karega; jo error
  aaye wohi screen par dikhega.
- Ye Muse ki private, bina-document wali service hai; Muse use badle to
  desktop ki tarah ye bhi toot sakta hai. Muse ki shartein manna user ki
  zimmedari hai.
