## Private mirror & automated sync

هذا المستودع **مِرآة (mirror) خاصة** للمشروع الأصلي
[`cinema-os/CinemaOS-Mobile`](https://github.com/cinema-os/CinemaOS-Mobile)،
ويُزامَن تلقائيًا معه. الرخصة تبقى **GPL-3.0** دون تغيير.

### الفروع
- **`main`** — فرع العمل الخاص بك (محتوى الأصل + إيداعاتك الخاصة).
- **`upstream-mirror`** — نسخة مطابقة (pristine) من فرع `cinemaos` الأصلي، تُحدَّث بالقوة. لا تُودِع فيه.

### آلية المزامنة
- ملف السير: `.github/workflows/upstream-sync.yml`
- المشغّلات: يوميًا الساعة **03:00 UTC** (مجدول) + يدويًا عبر **workflow_dispatch**.
- في كل تشغيل يقوم بـ: جلب فروع الأصل + الوسوم، تحديث `upstream-mirror`، نشر كل الوسوم، ثم دمج الأصل داخل `main`.

### تشغيل المزامنة يدويًا
```
gh workflow run upstream-sync.yml -R <owner>/<repo>
# أو: تبويب Actions -> "Upstream sync" -> Run workflow
```

### تحديث نسختك الخاصة
أودِع في `main` كالمعتاد. إيداعاتك محفوظة، وتُدمج تغييرات الأصل فوقها.

### حل التعارضات
عند حدوث تعارض يتوقف التشغيل ويُبلِّغ بخطأ — لا يُستبدل أي شيء بالقوة. الحل محليًا:
```
git fetch origin
git checkout main
git merge origin/upstream-mirror
# عالج التعارض ثم أودِع ثم ارفع
git push origin main
```

### فحص الحالة
```
gh run list --workflow=upstream-sync.yml -R <owner>/<repo>
git log --oneline -5
git tag | wc -l
```
