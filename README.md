# 🚀 EnginePreview — محرك ثلاثي الأبعاد مع تحديثات ذكية

تطبيق أندرويد (Kotlin + Compose + OpenGL ES) يضم معاينة محرك رسوم ثلاثي الأبعاد،
ولعبة Frontline Command التكتيكية، ومراقبة حية للأداء — مع **نظام تحديثات متكامل**:
توقيع موحّد لكل الإصدارات + تحديثات دلتا (تُنزَّل التحديثات فقط لا التطبيق كاملًا).

## 📲 التثبيت والتحديثات

| الخطوة | الملف | الحجم |
|---|---|---|
| أول تثبيت | [`EnginePreview-v1.0.2.apk`](https://github.com/mimr5445-dev/abk2/releases/latest) | ~11 م.ب |
| كل تحديث بعده | رقعة دلتا `update-*.patch` تُنزَّل داخل التطبيق | ~0.8 م.ب فقط |

- يُثبَّت كل تحديث **فوق التطبيق الحالي** بنفس التوقيع — دون فقد أي بيانات.
- التطبيق يفحص التحديثات تلقائيًا عند الفتح، ويُنزّل **التحديث فقط** (رقعة دلتا)
  فوق نسخته المثبَّتة، مع تحقق كامل من SHA-256 والتوقيع قبل التثبيت.
- كل الإصدارات موقَّعة بمفتاح واحد: `keystore/release.jks` — [تفاصيل المفتاح](keystore/README.md).

**الإصدارات:** [github.com/mimr5445-dev/abk2/releases](https://github.com/mimr5445-dev/abk2/releases)

## 🛠️ إصدار تحديث جديد

```bash
python3 tools/prepare_release.py 1.0.3   # رفع رقم الإصدار
git add -A && git commit -m "release: v1.0.3" && git push
```

خط البناء الآلي (GitHub Actions) يتولى تلقائيًا: بناء APK + توقيع بالمفتاح الموحد +
التحقق من البصمة + بناء رقعة دلتا من الإصدار السابق + نشر GitHub Release.

أو ابنِ محليًا بنفس التوقيع: `tools/build_release.sh`

## 📚 التوثيق

- [`UPDATE_SYSTEM.md`](UPDATE_SYSTEM.md) — كيف يعمل نظام التحديثات والدلتا كاملًا
- [`keystore/README.md`](keystore/README.md) — توقيع موحّد لكل الإصدارات وتحذيراته
- [`releases/snapshot/`](releases/snapshot/) — لقطة من أحدث حزم الإصدار (APK + رقعة + update.json)
