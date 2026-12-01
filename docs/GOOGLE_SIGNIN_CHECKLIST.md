# قائمة تحقق دخول المشرف بـ Google — قبل كل إصدار

لا تُرفع نسخة للمتجر حتى تُؤكَّد البنود التالية. غياب أحدها أعاد عطل 2.9.0 (زر Google صامت أو غائب).

## 1. معرّف ويب OAuth في الحزمة

- الحقل `ADMIN_GOOGLE_WEB_CLIENT_ID` في بناء الإصدار غير فارغ ويطابق النمط `*.apps.googleusercontent.com`.
- المصدر: خاصية/بيئة `MINBAR_ADMIN_GOOGLE_WEB_CLIENT_ID_RELEASE`، وإلا المعرّف الاحتياطي في `app/build.gradle.kts`:
  `502388954405-gak0aso996p37run9ohovjbinv31r3vk.apps.googleusercontent.com`
- الحارس `python3 tools/check_google_web_client.py --apk …` أو `--aab …` يفشل البناء إن غاب المعرّف عن الحزمة (مربوط في `pr-check` و`bundle-with-assets`).

## 2. عميل أندرويد في Google Cloud

- مشروع Google Cloud رقم `502388954405`.
- عميل أندرويد OAuth لحزمة `com.ali.menbaradkshk`.
- بصمة **SHA-1 لتوقيع تطبيق Play** (App signing certificate من Play Console، ليست بصمة مفتاح الرفع وحدها) مسجّلة على هذا العميل.

## 3. نقاط الخادم (minbar-api)

- `GET https://minbar-api.mushafak.workers.dev/v1/auth/google-ready` يعيد `{ "ready": true }`.
- `POST /access/redeem` يقبل رمز الربط (٨ خانات) **بلا** ترويسة هوية (توافق 2.9.0)؛ الرمز الخاطئ `400` لا `401`.
- `POST /admin/session/exchange` يميّز: `invalid_identity` (401)، `not_authorized` (403)، `blocked` (403).
- بعد نشر الخادم: خطوة «برهان الحياة» في `minbar-cloud` تفحص `/v1/probe` و`/v1/auth/google-ready`.

## 4. الرسائل على الجهاز

- فشل الشبكة أو المهلة أو غياب الحساب أو خطأ SHA أو 4xx/5xx يظهر رسالة عربية واضحة، لا صمت.
- زر «تسجيل الدخول بـ Google» ظاهر في شاشة دخول المشرف.
