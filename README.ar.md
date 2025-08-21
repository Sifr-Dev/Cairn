<div dir="rtl" align="right">

<img src="assets/negative-mark.svg" alt="Negative" width="64" />

# Cairn

سجلّ إثبات أصل للـ artifacts مقاوم للعبث: cairns غير قابلة للتغيير، وإفادات
(attestations) مترابطة بالتجزئة، وقابلة للتحقق دون اتصال.

[![Java 27](https://img.shields.io/badge/Java-27-orange)](pom.xml)
[![CI](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml/badge.svg)](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**اللغات:** [English](README.md) | العربية

Negative — SIFR Engineering Renaissance

## ما هو Cairn

Cairn خدمة HTTP تسجّل من أين جاء artifact البناء. الـ cairn هو ترويسة (header)
غير قابلة للتغيير — عنوان subject URI وبصمة SHA-256 للـ artifact — إضافةً إلى
تسلسل append-only من الإفادات: مَن بناه، ومن أي مدخلات، وبأي مظاريف توقيع
(signature envelopes)، وما استنتجه المدقّق. كل إفادة تُجزّئ حقولها مع تجزئة
سابقتها، لذا يستطيع السجل إعادة حساب السلسلة كاملة من البايتات المخزّنة والإشارة
إلى الحلقة التي لم تعد مطابقة.

هذا سجلّ (registry)، وليس نظام بناء ولا سجل شفافية (transparency log). يخزّن
الأدلة ويجعل التعديل قابلًا للكشف؛ لا ينفّذ عمليات بناء ولا ينشر إلى سجل عام
append-only.

## القدرات الحالية

كل ما يلي منفَّذ في هذا المستودع وله اختبار أو أمر يمارسه.

- **ترويسات cairn غير قابلة للتغيير.** الـ subject (أي URI مثل `pkg:`،
  `oci://`، `git+https://`)، وبصمة المحتوى، ونوع الوسائط، والوصف تُكتب مرة
  واحدة. تجزئة البداية (genesis hash) تلتزم بها، فتعديل الترويسة يُبطل السلسلة.
  `CairnController#create`، `ChainHasher#genesisHash`،
  `ChainVerifierTest#headerTamperingIsDetected`.
- **سلسلة تجزئة append-only.** تحمل الإفادات اسم الباني، ومسند JSON حرّ
  (predicate)، ومظاريف توقيع، وملاحظة.
  `entryHash = SHA-256(framed(cairnId, seq, kind, builder, payloadDigest,
  signaturesJson, note, prevHash))`، حيث تُسبق الصورة السابقة (pre-image) بطول
  كل حقل حتى لا تنزاح القيم بين الفواصل.
  `ChainHasherTest` (13 اختبارًا)، `ChainVerifierTest` (12 اختبارًا).
- **كشف العبث من البايتات المخزّنة.** يعيد التحقق تجزئة نص الحمولة المخزّن،
  ويعيد حساب كل تجزئة إفادة، ويتحقق من استمرارية التسلسل، وارتباط السابق،
  والرأس المسجّل، والعدد المسجّل. يعدّل اختبار الـ API الصفّ بـ SQL ويثبت أن
  التحقق التالي يعيد `INVALID` مع `PAYLOAD_DIGEST_MISMATCH`.
  `AttestationChainApiTest#outOfBandPayloadEditIsDetectedAndBlocksFurtherAppends`،
  `CairnServiceTest#verifyDetectsDirectPayloadTampering`.
- **كتابات وقراءات مشروطة.** يتطلب `POST .../attestations` ترويسة `If-Match`
  تحمل ETag الحالي للـ cairn (`428` عند غيابها، و`412` مع ETag الحالي عند
  التقادم، و`400` عند صيغة غير صالحة). ويدعم `GET` الترويسة `If-None-Match`
  ويعيد `304`. يُشتق ETag من عمود `@Version` في JPA، لذا يتشارك الطلب المشروط
  والقفل المتفائل العدّاد نفسه. `AttestationChainApiTest`، `ETagsTest`.
- **الاستعلامات.** ترشيح بـ `subject` و`digest` و`status` تربطًا منطقيًا؛
  والتقسيم إلى صفحات مستقر (`created_at DESC, id DESC`) ويعيد `totalItems`
  و`totalPages` و`hasNext` و`X-Total-Count`. `CairnQueryApiTest`،
  `CairnRepositoryTest#paginationIsStableAcrossPages`.
- **PostgreSQL في الإنتاج وH2 في الاختبارات.** Flyway يملك المخطط
  (`src/main/resources/db/migration/V1__initial_schema.sql`)؛ يعمل هذا الـ DDL
  نفسه على PostgreSQL 17 وH2 2.5 في وضع PostgreSQL، ويتحقق Hibernate منه عند
  الإقلاع في كليهما. قيود فريدة على `(subject, subject_digest)` و
  `(cairn_id, seq_no)`، وفهارس status/digest/created-at، وقفل متفائل بـ
  `@Version`، وأعمدة تدقيق (`created_by/at`، `updated_at`،
  `last_verified_by/at`، `revocation_reason`).
- **مصادقة JWT bearer بمصفوفة مُختبَرة.** الأدوار `READER` و`ATTESTOR` و`ADMIN`؛
  و`ADMIN` يضمّ الآخرين عند تحويل الرمز. قواعد URL تحمي actuator والمستندات؛
  و`@PreAuthorize` على كل دالة تحكم. `SecurityMatrixTest` (11 اختبارًا)،
  `TokenApiTest` (6)، `JwtAuthoritiesConverterTest` (8).
- **RFC 7807 في كل مكان.** أخطاء التحقق تحمل امتداد `errors[]`؛ واستجابات
  مرشّحات الأمان (401/403/429) بصيغة problem+json أيضًا؛ ولا يُعاد نص الاستثناء
  الداخلي أبدًا. كل مستند problem يحمل `correlationId`. `CairnCrudApiTest`،
  `ApiExceptionHandler`.
- **سطح تشغيلي.** Actuator `health` (مع مجموعتي liveness/readiness)، و`info`
  (صيغة السلسلة)، و`prometheus` و`metrics` (للـ admin فقط). عدادات مخصّصة:
  `cairn.chain.verifications`، `cairn.chain.verify.duration`،
  `cairn.attestations.appended`، `cairn.cairns.created`. سجلات ECS JSON على
  الكونسول مع ربط `X-Request-Id` بـ MDC؛ وتتبّع OpenTelemetry عبر
  `spring-boot-starter-opentelemetry`، وتصدير OTLP معطّل ما لم يُفعَّل.
  `ActuatorTest`، `CorrelationIdFilterTest`.
- **توثيق عقد-أولًا (contract-first).** springdoc يولّد OpenAPI 3؛ و`openapi.json`
  مُلتزَم في المستودع، و`OpenApiContractTest` يفشل عندما تختلف مجموعة المسارات
  المولّدة. Swagger UI يُخدم على `/swagger-ui/index.html`.
- **التغليف.** Dockerfile متعدد المراحل (بناء بـ JDK ← تشغيل بـ JRE، مستخدم غير
  مميّز، فحص جاهزية)، و`docker-compose.yml` مع PostgreSQL وفحوص صحة، وسير عمل CI
  يشغّل Maven verify، ووظيفة تكامل مع خدمة PostgreSQL، وبناء حاوية.

## البدء السريع

يتطلب JDK 27 وMaven 3.10. مصدر البيانات الافتراضي في الإنتاج هو PostgreSQL؛
لتشغيل بلا اعتماديات خارجية استخدم profile `local` الذي يعمل على H2 في وضع
PostgreSQL.

```sh
mvn -q -DskipTests package
java -jar target/cairn.jar --spring.profiles.active=local
```

في طرفية أخرى، أصدر رمزًا وأنشئ cairn. عملاء التطوير مدرجون في
`application.yml`، ويرفضهم profile `prod`.

```sh
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' \
  -d '{"clientId":"cairn-attestor","clientSecret":"attestor-dev-secret"}' \
  | jq -r .accessToken)

curl -s -X POST http://127.0.0.1:8080/api/v1/cairns \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"subject":"pkg:maven/org.example/greeter@1.2.0",
       "subjectDigest":"sha256:1111111111111111111111111111111111111111111111111111111111111111",
       "mediaType":"application/vnd.oci.image.manifest.v1+json",
       "description":"release 1.2.0"}'
```

استجابة حقيقية من هذه الآلة (مختصرة):

```json
{
  "id": "7fce6d34-2c57-4d54-a0c6-5502675d8d82",
  "status": "UNVERIFIED",
  "genesisHash": "28848e5092137b3d3402025d13d4d6f8968172c05105c4a48a7fa50e9d8ee0eb",
  "headHash": "28848e5092137b3d3402025d13d4d6f8968172c05105c4a48a7fa50e9d8ee0eb",
  "attestationCount": 0,
  "version": 0
}
```

أضف أول إفادة باستخدام `ETag` من استجابة الإنشاء، ثم تحقّق:

```sh
CAIRN=7fce6d34-2c57-4d54-a0c6-5502675d8d82

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/attestations" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H 'If-Match: "v0"' \
  -d '{"kind":"BUILD","builder":"github://Sifr-Dev/Cairn/.github/workflows/ci.yml@refs/heads/main",
       "predicate":{"slsa":"1.0","invocation":{"id":"run-42"}},
       "signatures":[{"keyId":"ci-key-1","algorithm":"ed25519","value":"c2lnbmF0dXJl"}],
       "note":"built by CI"}'

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/verify" \
  -H "Authorization: Bearer $TOKEN"
```

استجابة التحقق هي
`{"outcome":"VALID","entriesChecked":1,"failures":[],"status":"VERIFIED", ...}`
ويتقدّم ETag للـ cairn إلى `"v2"`. وإعادة `GET /api/v1/cairns/$CAIRN` مع
`If-None-Match: "v2"` تعيد `304`.

### مع PostgreSQL والحاويات

```sh
cp .env.example .env        # replace every value
docker compose up --build
curl -fsS http://127.0.0.1:8080/actuator/health/readiness
```

يشغّل ملف compose الخدمة تحت profile `prod`، الذي يرفض الإقلاع بالأسرار
التطويرية (`ProductionSafetyCheck`، `ProductionSafetyCheckTest`).

### الأدوار

| الدور | يستطيع |
|---|---|
| `READER` | قراءة cairns والسلاسل والاستعلامات وactuator `info` |
| `ATTESTOR` | كل ما يستطيعه القارئ، إضافةً إلى إنشاء cairns وإلحاق الإفادات وتشغيل التحقق |
| `ADMIN` | كل ما يستطيعه المُصدِّق (attestor)، إضافةً إلى إبطال cairns وقراءة `/api/v1/admin/stats` ومقاييس actuator |

## مرجع الواجهة البرمجية (API)

| الطريقة | المسار | الدور المطلوب | ملاحظات |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | — | بيانات العميل → JWT بصيغة HS256 صالح 15 دقيقة |
| `POST` | `/api/v1/cairns` | ATTESTOR | `201`، `Location`، `ETag: "v0"` |
| `GET` | `/api/v1/cairns` | READER | مرشحات `subject`، `digest`، `status`؛ و`page`، `size` |
| `GET` | `/api/v1/cairns/{id}` | READER | السلسلة كاملة؛ يدعم `If-None-Match` |
| `GET` | `/api/v1/cairns/{id}/attestations` | READER | السلسلة بصفحات |
| `GET` | `/api/v1/cairns/{id}/attestations/{sequence}` | READER | حلقة واحدة |
| `POST` | `/api/v1/cairns/{id}/attestations` | ATTESTOR | يتطلب `If-Match` |
| `POST` | `/api/v1/cairns/{id}/verify` | ATTESTOR | يعيد حساب السلسلة ويسجّل النتيجة |
| `POST` | `/api/v1/cairns/{id}/revoke` | ADMIN | نهائي؛ يمنع أي إلحاق لاحق |
| `GET` | `/api/v1/admin/stats` | ADMIN | أعداد حسب الحالة |
| `GET` | `/actuator/health`، `/actuator/info` | — | فحوص عامة |
| `GET` | `/actuator/prometheus`، `/actuator/metrics` | ADMIN | scrape/metrics |
| `GET` | `/v3/api-docs`، `/swagger-ui/**` | — | OpenAPI 3 وواجهة Swagger |

الأخطاء بصيغة `application/problem+json` وتحمل `type` و`title` و`status`
و`detail` و`instance` و`correlationId` (مع `errors[]` لأخطاء التحقق). أنواع
المشكلات المنفّذة: `validation`، `cairn-not-found`، `attestation-not-found`،
`duplicate-cairn`، `invalid-state`، `precondition-required`،
`precondition-failed`، `payload-too-large`، `unauthenticated`، `forbidden`.

### الإعدادات

كل الإعدادات تُمرَّر عبر متغيرات البيئة. profile `prod` لا يوفّر قيمًا
افتراضية للأسرار ويرفض الإقلاع بدونها.

| المتغير | الافتراضي (profile local/الافتراضي) | الوصف |
|---|---|---|
| `CAIRN_DB_URL` | `jdbc:postgresql://localhost:5432/cairn` | عنوان JDBC لقاعدة البيانات |
| `CAIRN_DB_USER` | `cairn` | مستخدم قاعدة البيانات |
| `CAIRN_DB_PASSWORD` | `cairn` | كلمة مرور قاعدة البيانات (إلزامية في `prod`) |
| `CAIRN_DB_POOL_SIZE` | `10` (و`20` في `prod`) | أقصى حجم لمجمّع Hikari |
| `CAIRN_PORT` | `8080` | منفذ HTTP |
| `CAIRN_JWT_SECRET` | سرّ تطويري | مفتاح توقيع HS256 (32 بايت على الأقل؛ إلزامي في `prod`) |
| `CAIRN_JWT_ISSUER` | `cairn` | قيمة `iss` التي تُتحقَّق |
| `CAIRN_READER_ID` / `CAIRN_READER_SECRET` | `cairn-reader` / `reader-dev-secret` | عميل بدور reader |
| `CAIRN_ATTESTOR_ID` / `CAIRN_ATTESTOR_SECRET` | `cairn-attestor` / `attestor-dev-secret` | عميل بدور attestor |
| `CAIRN_ADMIN_ID` / `CAIRN_ADMIN_SECRET` | `cairn-admin` / `admin-dev-secret` | عميل بدور admin |
| `CAIRN_RATE_LIMIT_PER_MINUTE` | `120` | معدل الطلبات لكل principal في الدقيقة |
| `CAIRN_RATE_LIMIT_BURST` | `120` | حجم الانفجار (burst) |
| `CAIRN_TRUST_FORWARDED_HEADERS` | `false` (و`true` في compose) | الثقة بترويسات `X-Forwarded-*` خلف وكيل |
| `CAIRN_CORS_ORIGINS` | فارغ | أصول CORS المسموحة (مفصولة بفواصل) |
| `CAIRN_TRACE_SAMPLE` | `0.1` | نسبة أخذ عينات التتبّع |
| `CAIRN_OTLP_ENABLED` | `false` (و`true` في `prod`) | تفعيل تصدير OTLP |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | عنوان مجمّع OTLP |
| `CAIRN_LOG_FORMAT` | `ecs` | صيغة سجل الكونسول |
| `CAIRN_VERSION` / `CAIRN_GIT_COMMIT` | `0.1.0` / `unknown` | بيانات تُعرض في actuator `info` |

ملاحظة: TTL للـ JWT مضبوط في `application.yml` على `15m`، والفاصل الزمني
للتحقق من Flyway مُفعّل (`validate-on-migrate: true`)، و`ddl-auto: validate`
(أي أن Hibernate لا ينشئ المخطط، بل يتحقق منه فقط).

## التحقق

شُغِّل على هذه الآلة، JDK 27.0.1.1 (Arch OpenJDK)، Maven 3.10.0:

```sh
$ mvn -B verify
...
[INFO] Tests run: 145, Failures: 0, Errors: 0, Skipped: 0     # surefire: unit + MockMvc
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 4       # failsafe: PostgreSQL ITs
[INFO] BUILD SUCCESS
```

تغطية المجالات المطلوبة حسب صنف الاختبار:

| المجال | الاختبارات | الصنف |
|---|---|---|
| JSON القانوني والتجزئة | 9 + 13 | `CanonicalJsonTest`، `ChainHasherTest` |
| سلامة السلسلة والعبث | 12 | `ChainVerifierTest` |
| دلالات ETag | 7 | `ETagsTest` |
| عقد HTTP (CRUD، 304، 412، 428، 400، 405، 415، 413) | 16 | `CairnCrudApiTest` |
| سلوك الإلحاق/التحقق/الإبطال | 12 | `AttestationChainApiTest` |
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

اختبارات التكامل الأربعة المتخطّاة هي `PostgresContainerIT` (3 اختبارات،
Testcontainers) و`PostgresServiceIT` (اختبار واحد، PostgreSQL يوفّره البيئة).
**Docker غير مثبّت على هذه الآلة** (`docker: command not found`؛ يوجد `podman`
لكن دون مقبس متوافق مع Testcontainers)، لذا تُخطّيت محليًا. تشغيل `local`
المذكور أعلاه جرى على H2 في وضع PostgreSQL مع ترحيل Flyway نفسه.

نُفِّذت أيضًا دورة تشغيل حقيقية في 2025-05-06: بدء الخدمة بـ profile `local`
على منفذ بديل، وإصدار رمز، وإنشاء cairn (`ETag: "v0"`)، وإلحاق إفادة
(`If-Match: "v0"`)، والتحقق (`outcome":"VALID"`)، والتأكد من `304` مع
`If-None-Match: "v2"`، ومن `428` عند غياب `If-Match`، ومن أن Swagger UI يعيد
`200`. نجحت كلها.

## البنية

```text
dev.sifr.cairn
├── domain/       canonical JSON, chain hashing, verification, ETags   (no Spring, no JPA)
├── persistence/  Cairn and Attestation entities, Spring Data repositories
├── service/      use cases: create, append, verify, revoke, search; transactions
├── api/          controllers, DTOs, RFC 7807 exception handler, problem writer
├── security/     JWT authorities, issuer, entry point, rate limiter, correlation id
├── config/       security chain, CORS, OpenAPI, properties, production guard
└── observability/metrics and info contributor
```

**صيغة السلسلة.** للإفادة رقم *n*: `prevHash(n) = entryHash(n-1)`، مع
`entryHash(0) = genesisHash = SHA-256(cairn header)`. صورة التجزئة مفصولة
بأسطر ومُسبقة بالأطوال (`name:<utf8 byte length>:<value>`)، مع علامة null
متميّزة عن النص الفارغ. تُقنَّن (canonicalise) الحمولات قبل التجزئة (مفاتيح
مرتّبة، أرقام مُطبَّعة، تهريب أدنى)، والنص القانوني — لا كائن مُعاد تسلسله — هو
ما يُخزَّن ويُتحقَّق منه. ترتيب التوقيعات جزء من التجزئة.

**لماذا ETag هو الإصدار.** كل من الطلبات المشروطة والقفل المتفائل يحتاج إلى
مُدقِّق يتغيّر مع كل انتقال حالة. استخدم عدّاد `@Version` في JPA لكليهما يزيل
صنفًا من الأخطاء حيث تنجح شرطية HTTP لكن كتابة قاعدة البيانات تُفقد.

**لماذا يتطلب الإلحاق `If-Match`.** منتجان يلحقان بالـ cairn نفسه دون شرط
مسبق قد يفرّعان رؤية المنتج للتاريخ بصمت. اشتراط ETag الحالي يجعل تعارض الكاتب
الثاني صريحًا (`412`) بدلًا من ضمني.

تفاصيل أكثر: [`docs/OPERATIONS.md`](docs/OPERATIONS.md) (أهداف SLO، أنماط
الفشل، دليل التشغيل) و[`docs/THREAT-MODEL.md`](docs/THREAT-MODEL.md) (ما تثبته
السلسلة وما لا تثبته). النسختان العربية في
[`docs/ar/OPERATIONS.md`](docs/ar/OPERATIONS.md) و
[`docs/ar/THREAT-MODEL.md`](docs/ar/THREAT-MODEL.md).

## القيود

هذه قيود حقيقية، وليست بنود خارطة طريق متنكّرة في صورة تحفّظات.

1. **التوقيعات تُسجَّل ولا تُتحقَّق.** يتحقق السجل من مظروف التوقيع (أحرف
   المعرّف، وقائمة الخوارزميات المسموحة، والترميز) ويربطه بالسلسلة، لكن لا يوجد
   سجل مفاتيح ولا تحقق تشفيري من بايتات التوقيع. نتيجة `VERIFIED` تعني «السلسلة
   سليمة»، لا «موقَّعة من باني موثوق».
2. **إعادة صياغة كاملة لا يمكن كشفها بالتجزئة وحدها.** فاعل يستطيع إعادة كتابة
   كل إفادة والعدد والرأس يمكنه إنتاج سلسلة متسقة داخليًا.
   `ChainVerifierTest#fullyReforgedChainIsInternallyConsistent` يوثّق هذا عمدًا.
   الحماية المستقلة تتطلب توقيعًا خارجيًا على الرأس (مثل توقيع cosign مخزّن
   كـ predicate ويُتحقق منه خارجيًا) أو تخزينًا WORM/append-only.
3. **المُصدِر المضمَّن للتشغيل المكتفي بذاته.** رموز HS256 تصدرها الخدمة من
   أسرار العملاء المضبوطة. هذا مناسب للعروض والاختبارات، لكن النشر الإنتاجي
   ينبغي أن يستخدم مزوّد OIDC خارجيًا بمفاتيح غير متماثلة؛ وحينها يُزال endpoint
   الرموز وقائمة العملاء.
4. **تحديد المعدل لكل نسخة وفي الذاكرة.** تُصفَّر الدلاء عند إعادة التشغيل،
   وتسمح N نسخ بـ N ضعف المعدل المضبوط. إنه تحكم في القبول، لا حصة.
5. **لا تعدد مستأجرين ولا تصريح لكل subject.** أي attestor قد يلحق بأي cairn،
   وأي reader يقرأ كل شيء. لا حدود ملكية أو namespace.
6. **لا حذف ولا ضوابط احتفاظ.** الإبطال حالة وليس محوًا؛ قد تحتوي الحمولات
   بيانات وصفية حساسة ولا يوجد مسار تنقيح (redaction). الحمولات محدودة بـ
   64 KiB بالحجم القانوني.
7. **H2 ليست PostgreSQL.** profile الاختبار يستخدم H2 في وضع PostgreSQL على
   الـ DDL نفسه، وهذا يلتقط انحدارات المخطط وSQL لكن لا سلوك المخطِّط ولا دلالات
   التزامن ولا ميزات الإضافات. اختبارات تكامل PostgreSQL تغطي المخطط والسلسلة
   على خادم حقيقي، لا الحمل.
8. **لم تُشغَّل قياسات أداء.** هذا الملف لا يقدّم أي ادعاء عن زمن الاستجابة أو
   الإنتاجية.
9. **خدمة منطقة واحدة وكاتب واحد.** لا نسخ متماثل ولا انتخاب قائد ولا معالجة
   تعارض بين المناطق؛ الصحة تعتمد على primary واحد في PostgreSQL.

## خارطة الطريق (غير منفَّذ)

لا شيء مما يلي موجود في هذا المستودع اليوم:

- التحقق التشفيري من التوقيعات مقابل سجل مفاتيح/هويات (cosign، sigstore
  keyless، SPIFFE)؛
- توقيع خارجي أو Merkle checkpoint يجعل إعادة الصياغة الكاملة قابلة للكشف؛
- اكتشاف OpenID Connect ودعم المفاتيح غير المتماثلة لخادم الموارد؛
- تحديد معدل موزّع (Redis أو على مستوى البوابة)؛
- نطاقات تصريح لكل subject وعزل المستأجرين؛
- سياسات احتفاظ وتنقيح وحجز قانوني؛
- محوّل نشر إلى سجل شفافية (Rekor أو سجل داخلي)؛
- قياسات حمل وsoak وحقن أخطاء؛
- ملفات Kubernetes أو Helm.

## استكشاف الأخطاء

| العرض | السبب المحتمل | المعالجة |
|---|---|---|
| `401` من `/api/v1/auth/token` | `clientId`/`clientSecret` خطأ، أو عميل تطويري مع profile `prod` | استخدم عميلًا مضبوطًا في `cairn.security.clients` |
| `401` على كل الطلبات بعد النشر | تبديل `CAIRN_JWT_SECRET` دون إعادة إصدار الرموز | أعد إصدار الرموز؛ عمرها 15 دقيقة فقط |
| الخدمة ترفض الإقلاع في `prod` | أسرار تطويرية أو مفقودة | اضبط كل متغيرات `.env.example`؛ `ProductionSafetyCheck` يشرح الحقل الناقص |
| فشل Flyway عند الإقلاع | مخطط قاعدة البيانات لا يطابق الترحيلات | لا تعدّل `ddl-auto`؛ طابق `V1__initial_schema.sql` أو استعد نسخة متسقة |
| `428 Precondition Required` | إلحاق بلا `If-Match` | أرسل ETag الحالي من `GET` أو من استجابة الإنشاء/التحقق |
| `412 Precondition Failed` | ETag قديم | اقرأ ETag الحالي من ترويسة الاستجابة وأعد المحاولة |
| `409 invalid-state` | الـ cairn مُبطَل | الإبطال نهائي؛ أنشئ cairn جديدًا |
| `409 duplicate-cairn` | وجود `(subject, subjectDigest)` مسبقًا | استخدم الـ cairn القائم أو غيّر الـ digest |
| `413 Payload Too Large` | الحمولة القانونية تتجاوز 64 KiB | قلّل الـ predicate أو قسّمه |
| `429 Too Many Requests` | تجاوز حد 120/دقيقة لكل principal | انتظر `Retry-After` أو ارفع الحد أو انشر نسخًا |
| `404` لمعرّف cairn | UUID غير موجود أو خطأ في الصيغة | تحقق من الـ UUID |
| `400` مع `errors[]` | فشل تحقق (subject ليس URI، digest ليس `sha256:` + 64 hex، note > 2000 حرف) | صحّح الحقول المشار إليها |
| بطء `GET /api/v1/cairns/{id}` | السلسلة كاملة تُعاد في استجابة واحدة | استخدم `/attestations` بصفحات للسلاسل الكبيرة |
| فقدان البيانات في `local` | H2 في الذاكرة | استخدم PostgreSQL للاستمرارية |
| اختبارات التكامل متخطّاة | Docker غير متاح | شغّل PostgreSQL واضبط `CAIRN_IT_PG_*` أو استخدم CI |
| `address already in use` | المنفذ 8080 مشغول | غيّر `CAIRN_PORT` أو `--server.port` |
| Swagger متاح للعامة | السلوك الافتراضي | عطّل springdoc في الإنتاج إن لزم |

## روابط

- [README بالإنجليزية](README.md)
- [دليل التشغيل بالعربية](docs/ar/OPERATIONS.md) — [English](docs/OPERATIONS.md)
- [نموذج التهديد بالعربية](docs/ar/THREAT-MODEL.md) — [English](docs/THREAT-MODEL.md)
- [عقد OpenAPI](openapi.json)
- [سياسة الأمان](SECURITY.md)
- [الترخيص](LICENSE)

## الترخيص

MIT — راجع [LICENSE](LICENSE).

</div>
