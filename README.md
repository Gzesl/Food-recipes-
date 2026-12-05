# وصفتي الحلال — Wasfati Halal

تطبيق أندرويد عربي يحوّل فيديوهات الطبخ ومنشورات تيليجرام إلى وصفات عربية واضحة وحلال، ويربطها بمخزون مطبخك وقائمة مشترياتك.

An Arabic Android app that turns cooking videos and Telegram posts into clear, Halal recipes in Arabic, and connects them to your pantry and shopping list.

**[⬇️ تحميل آخر إصدار (APK) — Download the latest APK](https://github.com/Gzesl/Food-recipes-/releases/latest)**

---

## ماذا يفعل التطبيق؟

- **استخراج الوصفات من الفيديو:** الصق رابطاً من تيك توك أو إنستغرام أو يوتيوب، أو شارك الفيديو مباشرة إلى التطبيق من قائمة المشاركة.
- **قراءة النص داخل الفيديو:** يقرأ النصوص الظاهرة على الشاشة والكلام المنطوق والترجمات بأي لغة (يابانية، إنجليزية، كورية، عربية وغيرها) ويكتب الوصفة بعربية طبيعية.
- **استيراد جماعي من تيليجرام:** اختر ملف تصدير القناة (JSON أو HTML) لاستيراد مئات الوصفات المحفوظة دفعة واحدة.
- **بدائل حلال تلقائية:** يستبدل لحم الخنزير ومشتقاته والكحول والميرين والساكي ونبيذ الطبخ والبيرة والجيلاتين غير الحلال ببدائل حلال في المكونات والخطوات، مع ملاحظة توضّح كل استبدال. ولا تظهر المكونات المحرّمة أبداً في قائمة المقاضي.
- **ترتيب من الأسهل إلى الأصعب:** تُعرض الوصفات افتراضياً حسب درجة الصعوبة ثم الوقت.
- **مخزون المطبخ وقائمة المقاضي:** يقارن مكونات كل وصفة بما لديك، ويضيف الناقص إلى قائمة المقاضي. زر **«تم الشراء»** يضيف الكمية إلى المخزون، وزر **«تم الطبخ»** يخصم ما استُخدم.
- **تحديثات من داخل التطبيق:** زر **«البحث عن تحديث»** يحمّل الإصدار الجديد ويثبّته، مع إشعار تلقائي عند توفر تحديث.
- **نسخ احتياطي واستعادة** لكل الوصفات والمخزون والمشتريات في ملف واحد.

## طريقة الاستخدام

1. حمّل ملف `app-debug.apk` من [صفحة الإصدارات](https://github.com/Gzesl/Food-recipes-/releases/latest) وثبّته.
2. أنشئ مفتاح Gemini API مجانياً من [Google AI Studio](https://aistudio.google.com/apikey) وأدخله في تبويب **الإعدادات**.
3. شارك فيديو طبخ إلى التطبيق أو الصق رابطه، أو استورد أرشيف قناة تيليجرام من الإعدادات.

> يبقى مفتاح Gemini ووصفاتك على جهازك فقط. يُرسل محتوى الفيديو أو المنشور إلى Gemini عند الاستخراج فقط.

---

## Features (English)

- Extract recipes from TikTok, Instagram and YouTube links or from videos shared to the app.
- Reads on-screen text, speech and captions in any language and writes the recipe in natural Arabic.
- Bulk import from Telegram channel exports (JSON / HTML).
- Automatic Halal substitutions (pork, bacon, ham, lard, mirin, sake, cooking wine, beer, alcohol, non-Halal gelatin) in ingredients and steps; Haram items never reach the shopping list.
- Recipes sorted from easiest to hardest by default.
- Pantry inventory and shopping list: "Bought" adds stock, "Cooked" deducts what the recipe used.
- In-app updates from GitHub Releases (no account or token needed) with background update notifications.

## Tech

Kotlin · Jetpack Compose · Room · DataStore · WorkManager · OkHttp · Gemini API.
Every push to `main` builds, tests, signs and publishes a release through GitHub Actions.
