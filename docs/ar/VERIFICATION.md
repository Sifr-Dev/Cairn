# التحقق

**اللغات:** [English](../VERIFICATION.md) | العربية

شغّل من مجلد الاستنساخ بـ JDK 27 وMaven 3.10:

```sh
mvn -B verify
```

على جهازي (JDK 27.0.1.1، Maven 3.10.0):

```console
[INFO] Tests run: 145, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 4       # failsafe: PostgreSQL ITs
[INFO] BUILD SUCCESS
```

الاختبارات الأربعة المتخطّاة هي `PostgresContainerIT` (ثلاثة اختبارات،
Testcontainers) و`PostgresServiceIT` (اختبار واحد، PostgreSQL يوفّره البيئة).
Docker غير مثبّت على جهازي، لذا تُخطّى محليًا؛ ويُشغَّل profile `local` على H2 في
وضع PostgreSQL مع ترحيل Flyway نفسه.

## التغطية حسب صنف الاختبار

| المجال | الاختبارات | الصنف |
|---|---|---|
| JSON القانوني والتجزئة | 9 + 13 | `CanonicalJsonTest`، `ChainHasherTest` |
| سلامة السلسلة والعبث | 12 | `ChainVerifierTest` |
| دلالات ETag | 7 | `ETagsTest` |
| عقد HTTP (CRUD، 304، 412، 428، 400، 405، 415، 413) | 16 | `CairnCrudApiTest` |
| سلوك الإلحاق والتحقق والإبطال | 12 | `AttestationChainApiTest` |
| الاستعلامات والتقسيم | 7 | `CairnQueryApiTest` |
| مصفوفة التصريح و401/403 | 11 | `SecurityMatrixTest` |
| إصدار الرموز وفكّها | 6 | `TokenApiTest` |
| تحديد المعدل | 3 | `RateLimitTest` |
| CORS | 2 | `CorsTest` |
| actuator والمقاييس والتتبّع | 6 | `ActuatorTest` |
| عقد OpenAPI | 3 | `OpenApiContractTest` |
| الاستمرارية والفرادة والقفل المتفائل | 8 | `CairnRepositoryTest` |
| سلوك الخدمة | 15 | `CairnServiceTest` |
| سباكة الأمان | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`، `CorrelationIdFilterTest`، `ProductionSafetyCheckTest` |

## CI

يشغّل GitHub Actions الأمر `mvn verify` نفسه، ويضيف ما لا يستطيعه الجهاز المحلي:

- مهمة `verify` تشغّل اختبارات الوحدة والـ API وثلاثة اختبارات Testcontainers
  مقابل `postgres:17-alpine` بلا تخطٍّ.
- مهمة `postgres` تشغّل `PostgresServiceIT` مقابل حاوية خدمة PostgreSQL 17.
- مهمة `container` تبني صورة المراحل المتعددة.

آخر تشغيل على `main` هو
[46580235149](https://github.com/Sifr-Dev/Cairn/actions/runs/46580235149).
