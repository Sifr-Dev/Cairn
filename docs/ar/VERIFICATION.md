# التحقق

**اللغات:** [English](../VERIFICATION.md) | العربية

شغّل من مجلد الاستنساخ بـ JDK 27 وMaven 3.10:

```sh
mvn -B clean verify
```

آخر تشغيل على عتاد القياس (JDK 27.0.1.1، Maven 3.10.0، Docker متاح) أنتج:

```console
[INFO] Tests run: 191, Failures: 0, Errors: 0, Skipped: 0
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[WARNING] Tests run: 1, Failures: 0, Errors: 0, Skipped: 1
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 1
[INFO] BUILD SUCCESS
```

السطر الأول من surefire (اختبارات الوحدة وMockMvc). والثاني من `PostgresContainerIT`
الذي يشغّل `postgres:17-alpine` عبر Testcontainers وينفّذ ثلاثة اختبارات عليها.
والثالث من `PostgresServiceIT` الذي يحتاج `CAIRN_IT_PG_URL` و`CAIRN_IT_PG_USER`
و`CAIRN_IT_PG_PASSWORD` ويُتخطّى عند غيابها. والرابع ملخص failsafe.

المجموع 195 دالة اختبار: 194 تُنفَّذ وواحدة تُتخطّى على جهاز بلا عنوان خدمة
PostgreSQL.

## التغطية حسب صنف الاختبار

| المجال | الاختبارات | الصنف |
|---|---|---|
| JSON المعياري والتجزئة | 9 + 13 | `CanonicalJsonTest`، `ChainHasherTest` |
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
| التحقق من التوقيع الهجين | 10 + 4 + 8 | `HybridSignatureVerifierTest`، `HybridSignatureVectorsTest`، `HybridAttestationApiTest` |
| البيانات والمظاريف | 4 + 8 | `SignaturePayloadTest`، `SignatureEnvelopeTest` |
| البنّاؤون ودورة حياة المفاتيح | 5 | `BuilderApiTest` |
| نقاط التحقق وحالات الثقة | 6 + 1 | `CheckpointApiTest`، `HybridTrustWithoutCheckpointApiTest` |
| سباكة الأمان | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`، `CorrelationIdFilterTest`، `ProductionSafetyCheckTest` |

## متجهات التوقيع

تشمل اختبارات التوقيع حالتَي NIST ACVP ML-DSA-65 `sigVer` المنشورتين
(`usnistgov/ACVP-Server`، tcId 43 وtcId 31) والاختبار 1 من RFC 8032 لـ Ed25519. وهي
محفوظة في `src/test/resources/vectors/` مع ملاحظة تشرح مصدر كل قيمة.

تستخدم حالات ACVP سياقًا غير فارغ في FIPS 204، لذا يستدعي اختبار المتجهات نسخة
التحقق الواعية بالسياق. أما بيانات Cairn نفسها فتستخدم السياق الفارغ دائمًا.

## profiles الاختبار

يستخدم profile الاختبار الافتراضي H2 2.5 في وضع PostgreSQL على ترحيلات Flyway نفسها
المستخدمة في الإنتاج. وهذا يلتقط انحدارات المخطط وSQL، لا سلوك المخطِّط ولا دلالات
التزامن ولا ميزات الإضافات. وتغطي اختبارات تكامل PostgreSQL المخطط والسلسلة على خادم
حقيقي، لا الحمل.

`PostgresContainerIT` ضمن تشغيل failsafe العادي ويحتاج Docker. و`PostgresServiceIT`
اختياري عبر متغيرات البيئة، وتشغّله مهمة CI باسم `postgres` مقابل حاوية خدمة
PostgreSQL 17.

## CI

يشغّل GitHub Actions الأمر `mvn verify` نفسه، ويضيف ما لا يستطيعه الجهاز المحلي:

- مهمة `verify` تشغّل اختبارات الوحدة والـ API واختبارات Testcontainers الثلاثة مقابل
  `postgres:17-alpine` بلا تخطٍّ.
- مهمة `postgres` تشغّل `PostgresServiceIT` مقابل حاوية خدمة PostgreSQL 17.
- مهمة `container` تبني صورة المراحل المتعددة.

شارة CI في الـ README تربط بآخر تشغيل على `main`.
