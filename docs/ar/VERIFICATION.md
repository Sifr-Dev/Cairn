# التحقق

**اللغات:** [English](../VERIFICATION.md) | العربية

شغّل من مجلد الاستنساخ بـ JDK 27 وMaven 3.10:

```sh
mvn -B clean verify
```

على جهازي (JDK 27.0.1.1، Maven 3.10.0، وDocker متاح):

```console
[INFO] Tests run: 191, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0       # failsafe: Testcontainers
[WARNING] Tests run: 1, Failures: 0, Errors: 0, Skipped: 1    # PostgresServiceIT، يحتاج CAIRN_IT_PG_URL
[INFO] BUILD SUCCESS
```

يشغّل `PostgresContainerIT` حاوية `postgres:17-alpine` عبر Testcontainers وينفّذ
اختباراته الثلاثة عليها. ويحتاج `PostgresServiceIT` إلى `CAIRN_IT_PG_URL`
و`CAIRN_IT_PG_USER` و`CAIRN_IT_PG_PASSWORD`، ويُتخطّى عند غيابها.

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
| التحقق من التوقيع الهجين | 10 + 4 + 8 | `HybridSignatureVerifierTest`، `HybridSignatureVectorsTest`، `HybridAttestationApiTest` |
| البيانات والمظاريف | 4 + 8 | `SignaturePayloadTest`، `SignatureEnvelopeTest` |
| البانون ودورة حياة المفاتيح | 5 | `BuilderApiTest` |
| نقاط التحقق، بما فيها الإلغاء الصريح | 6 + 1 | `CheckpointApiTest`، `HybridTrustWithoutCheckpointApiTest` |
| سباكة الأمان | 8 + 3 + 4 | `JwtAuthoritiesConverterTest`، `CorrelationIdFilterTest`، `ProductionSafetyCheckTest` |

## متجهات التوقيع

تشمل اختبارات التوقيع حالتَي NIST ACVP ML-DSA-65 `sigVer` المنشورتين
(`usnistgov/ACVP-Server`، tcId 43 وtcId 31) والاختبار 1 من RFC 8032 لـ Ed25519.
وهي محفوظة في `src/test/resources/vectors/` مع ملاحظة تشرح مصدر كل قيمة.

## CI

يشغّل GitHub Actions الأمر `mvn verify` نفسه، ويضيف ما لا يستطيعه الجهاز المحلي:

- مهمة `verify` تشغّل اختبارات الوحدة والـ API واختبارات Testcontainers الثلاثة
  مقابل `postgres:17-alpine` بلا تخطٍّ.
- مهمة `postgres` تشغّل `PostgresServiceIT` مقابل حاوية خدمة PostgreSQL 17.
- مهمة `container` تبني صورة المراحل المتعددة.

شارة CI في الـ README تربط بآخر تشغيل على `main`.
