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
- **صور حقيقية للأطباق:** صورة لكل وصفة من TheMealDB أو ويكيبيديا أو من الفيديو نفسه، محفوظة على الجهاز وتعمل بدون إنترنت.
- **وصفاتي والوصفات المقترحة:** قسمان منفصلان، ويبدأ قسم المقترحة بـ 77 وصفة حلال متنوعة من مطابخ كثيرة. احفظ ما يعجبك في «وصفاتي» بضغطة.
- **وصفات جديدة بالذكاء الاصطناعي بدون تحديث:** اكتب أي طلب (مثل «أكلات هندية بالدجاج») واضغط «توليد وصفات جديدة بالذكاء الاصطناعي».
- **وش أقدر أطبخ؟:** اختر ما عندك من قطعيات الدجاج واللحم، و«المجمدات والجاهزات» (برقر، زنجر، مسحب، نجت، سمبوسة، بطاطس مجمدة…)، والخبز والألبان والصلصات، أو أضف أي صنف آخر ويتعرف عليه الذكاء الاصطناعي.
- **الشيف الذكي:** دردشة عربية تطلب فيها أي طبق من أي بلد، مع حفظ الوصفة في «وصفاتي» وإضافة الناقص للمقاضي، أو «عبي لي الثلاجة» لعربة سوبرماركت كاملة مقسمة حسب الأقسام.
- **ملف ذائقتك:** يتعلم التطبيق ذوقك محلياً على جهازك مما تفتحه وتحفظه وتطبخه، ويعرض «مختارة لك»، مع إمكانية تحديد مكونات تتجنبها.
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
- Real dish photos (TheMealDB, Wikipedia or the video itself), cached on the device.
- "My recipes" kept separate from "Suggested recipes", which starts with 77 varied Halal recipes; any suggestion can be saved to My recipes.
- On-demand AI recipe generation from any request, so new recipes arrive without an app update.
- "What can I cook?" picker with chicken and meat cuts, a frozen & ready-made section (burgers, zinger, nuggets, samosa, fries…), breads, dairy and sauces; any other item can be added and recognised by AI.
- AI chef chat (Gemini) for dishes from any cuisine, with one-tap save and missing items to the shopping list, plus a full supermarket cart grouped by store section.
- Local taste profile built on the device from opened, saved, imported and cooked recipes, with a "For you" row and avoided ingredients.
- In-app updates from GitHub Releases (no account or token needed) with background update notifications.

## Tech

Kotlin · Jetpack Compose · Room · DataStore · WorkManager · OkHttp · Gemini API.
Every push to `main` builds, tests, signs and publishes a release through GitHub Actions.
