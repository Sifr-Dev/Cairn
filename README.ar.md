<div dir="rtl" align="right">

<p align="center"><img src="assets/brand/product.svg" alt="Cairn" width="64" height="64"></p>

# Cairn

سجلّ إثبات أصل لنواتج البناء مقاوم للعبث: cairns غير قابلة للتغيير، وإفادات مترابطة
بالتجزئة، وتوقيعات هجينة بـ ML-DSA-65 وEd25519، ونقاط تحقق موقّعة خارج السجل.

[![Java 27](https://img.shields.io/badge/Java-27-orange)](pom.xml)
[![CI](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml/badge.svg)](https://github.com/Sifr-Dev/Cairn/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

**الإصدار الحالي:** 0.1.2 ([سجل التغييرات](CHANGELOG.md))

**اللغات:** [English](README.md) | العربية

## ما هو Cairn

Cairn خدمة HTTP تسجّل من أين جاء ناتج البناء. «cairn» ترويسة تُكتب مرة واحدة،
تتكوّن من عنوان subject URI وبصمة SHA-256 لناتج البناء ونوع وسائط ووصف، إضافةً إلى
سلسلة إفادات للإلحاق فقط. كل إفادة تسمّي الباني، وتحمل مسند JSON حرًّا ومظروف توقيع أو
أكثر، وتجزّئ حقولها مع تجزئة سابقتها. ويعيد السجل حساب السلسلة من البايتات التي
خزّنها، فيُبلَّغ عن التعديل عند الحلقة التي حدث فيها بالضبط.

قد تحمل الإفادات توقيعًا هجينًا: توقيع ML-DSA-65 وفق FIPS 204 وتوقيع Ed25519 وفق
RFC 8032 على بصمة SHA-512 مفصولة النطاق لبيان معياري. ويسجّل البنّاؤون هويتهم وزوجًا من
المفاتيح العامة (ML-DSA-65 وEd25519) لدى السجل. ويعرض التحقق سلامة السلسلة وحالة
التوقيع وحالة نقطة التحقق كأجوبة منفصلة.

Cairn سجلّ. ليس نظام بناء ولا محرّك سياسات ولا سجل شفافية.

## الضمان، والضمان الذي لا يقدّمه

يضمن Cairn أن التاريخ المخزّن قابل لكشف العبث. إذا تغيّر صفّ أو حلقة أو تجزئة رأس أو
أحد حقول الترويسة التي تلتزم بها تجزئة البداية (subject أو البصمة أو نوع الوسائط) بعد
كتابتها، يعيد التحقق حساب السلسلة ويبلّغ عن الفشل مع رقم التسلسل. وإذا حمل البيان
توقيعًا هجينًا مسجّلًا وجب أن يتحقق المكوّنان معًا. وإذا طابقت نقطة تحقق موقّعة خارج
السجل الرأس الحالي، صارت إعادة كتابة السلسلة كاملة عدم تطابق في الرأس.

ولا يضمن Cairn أن ناتج البناء موثوق. التوقيع المتحقق منه يثبت أن مفتاحًا مسجّلًا
وقّع بيانًا. ولا يثبت أن الباني كان صادقًا، ولا أن المفتاح بقي حيث هُيّئ، ولا أن
المسند صحيح. ولا يستطيع كشف إعادة صياغة كاملة يفعلها فاعل يستطيع إعادة كتابة كل صف
والرأس المسجّل، إلا إذا حُفظت نقطة تحقق خارج قاعدة البيانات وتحققت هناك. وشرط نقطة
التحقق وإلغاؤه الوحيد معرَّفان في [docs/ar/TRUST.md](docs/ar/TRUST.md).

## الحدود

- **لا تكامل مع HSM أو KMS.** يحفظ Cairn المفاتيح العامة ويتحقق من التوقيعات. ليس فيه
  ربط بـ PKCS#11 أو HSM أو KMS سحابي. وحيازة المفتاح الخاص والتوقيع وتوليد nonce تبقى
  عند المنتج.
- **لا توليد مفاتيح.** لا توجد نقطة نهاية تنشئ مفتاحًا خاصًا أو تشتقه أو تستورده أو
  تصدّره، ولا نقطة نهاية للتوقيع. وتسجيل المفتاح يتطلب إثبات حيازة على بيان التسجيل.
- **نطاق المسار ما بعد الكمي هو التحقق من ML-DSA-65 فقط.** توجد حزمة واحدة:
  `hybrid-ml-dsa-65+ed25519`. لا يوجد توليد مفاتيح ML-DSA، ولا ML-DSA-44 أو
  ML-DSA-87، ولا ML-KEM، ولا نقل مقاوم للحوسبة الكمية. والتنفيذ يستخدم واجهة Bouncy
  Castle 1.87 الخفيفة المثبَّتة؛ ورفع إصدارها تغيير متعمد لجذر الثقة.
- **لا سجل شفافية ولا شاهد مستقل.** لا نشر إلى Rekor ولا سجل Merkle خارجي. نقطة
  التحقق توقيع، وليست سجلًا عامًّا.
- **لا ربط هوية.** تسجيل المفتاح تأكيد من المشغّل على ملكية المفتاح، لا OIDC ولا
  SPIFFE ولا ربط بلا مفاتيح.
- **الوصف بيانات وصفية.** يُكتب مرة واحدة عبر الـ API لكنه ليس جزءًا من تجزئة
  البداية، فلا يغطيه التحقق.
- **لا تعدد مستأجرين ولا تصريح لكل subject ولا حذف ولا ضوابط احتفاظ.**
- **لا قياسات أداء.** هذا الملف لا يقدّم أي ادعاء عن زمن الاستجابة أو الإنتاجية.

## البدء السريع

يتطلب JDK 27 وMaven 3.10 و`curl` و`jq`. يعمل profile `local` على H2 في الذاكرة
بوضع PostgreSQL، فلا تحتاج الجولة إلى قاعدة بيانات خارجية.

ابنِ الخدمة وشغّلها في وضع الثقة `LEGACY`. و`LEGACY` نافذة الترحيل التي تقبل مظروف
الإصدار 1 المستخدم أدناه. أما الوضع الافتراضي `STRICT` فلا يقبل إلا المغلف الهجين
الموصوف في [docs/ar/TRUST.md](docs/ar/TRUST.md)، ويحتاج عميلًا يوقّع البيان المعياري.

```sh
mvn -q -DskipTests package
java -jar target/cairn-*.jar --spring.profiles.active=local --cairn.trust.mode=LEGACY
```

في طرفية أخرى، أصدر رمزًا وأنشئ cairn. عملاء التطوير مدرجون في `application.yml`،
ويرفض profile `prod` الأسرار التطويرية.

```sh
TOKEN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' \
  -d '{"clientId":"cairn-attestor","clientSecret":"attestor-dev-secret"}' \
  | jq -r .accessToken)

CAIRN=$(curl -s -X POST http://127.0.0.1:8080/api/v1/cairns \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"subject":"pkg:maven/org.example/greeter@1.2.0",
       "subjectDigest":"sha256:1111111111111111111111111111111111111111111111111111111111111111",
       "mediaType":"application/vnd.oci.image.manifest.v1+json",
       "description":"release 1.2.0"}' \
  | jq -r .id)

echo "$CAIRN"
```

أضف أول إفادة باستخدام ETag من استجابة الإنشاء (`"v0"`)، ثم تحقّق:

```sh
curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/attestations" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H 'If-Match: "v0"' \
  -d '{"kind":"BUILD","builder":"github://Sifr-Dev/Cairn/.github/workflows/ci.yml@refs/heads/main",
       "predicate":{"slsa":"1.0","invocation":{"id":"run-42"}},
       "signatures":[{"keyId":"ci-key-1","algorithm":"ed25519","value":"c2lnbmF0dXJl"}],
       "note":"built by CI"}' \
  | jq '{sequence, entryHash, signatureState}'

curl -s -X POST "http://127.0.0.1:8080/api/v1/cairns/$CAIRN/verify" \
  -H "Authorization: Bearer $TOKEN" \
  | jq '{outcome, entriesChecked, signatureState, trustState, checkpointState}'
```

استجابة التحقق هي:

```json
{
  "outcome": "CHAIN_INTACT",
  "entriesChecked": 1,
  "signatureState": "LEGACY_UNVERIFIED",
  "trustState": "CHAIN_ONLY",
  "checkpointState": "CHECKPOINT_MISSING"
}
```

«السلسلة سليمة» و«باني موثوق» جوابان منفصلان عن قصد. مظروف الإصدار 1 يُسجَّل ويُربط
بالسلسلة، لكنه لا يُتحقق منه أبدًا ولا يجعل «cairn» بـ `TRUSTED`. ويتقدّم ETag إلى
`"v2"` بعد التحقق؛ وإعادة `GET /api/v1/cairns/$CAIRN` مع `If-None-Match: "v2"` تعيد
`304`.

### الإلحاق الموقّع

الوضع الصارم، وهو الافتراضي، يقبل مظاريف الإصدار 2 فقط:

1. `POST /api/v1/builders` يسجّل الهوية (`ADMIN`).
2. `POST /api/v1/builders/{id}/keys` يسجّل المفتاحين العامّين وتوقيعَي الإثبات على
   بيان التسجيل (`ADMIN`).
3. ابنِ بيان الإفادة بـ `SignaturePayload.attestationStatement`، ووقّع بصمة SHA-512
   بالمفاتيح المسجّلة، وألحق المغلف حاملًا `suite` و`payloadDigest` و`mlDsa`
   و`ed25519` (`ATTESTOR`).

لا يحتفظ السجل بمفاتيح خاصة وليس فيه نقطة نهاية للتوقيع. ولنقاط التحقق يعيد
`GET /api/v1/cairns/{id}/checkpoint` البيان والبصمة التاليين للتوقيع خارج السجل،
ويتحقق `POST /api/v1/cairns/{id}/checkpoints` من النتيجة ويحفظها.

### مع PostgreSQL والحاويات

يقدّم المستودع Dockerfile متعدد المراحل و`docker-compose.yml` مع PostgreSQL وفحوص
صحة. انسخ `.env.example` إلى `.env`، واستبدل كل قيمة، ثم شغّل ملف compose من جذر
مجلد الاستنساخ. ويشغّل ملف compose الخدمة تحت profile `prod`، الذي يرفض الإقلاع
بالأسرار التطويرية (`ProductionSafetyCheck`). وفحص الجاهزية على
`http://127.0.0.1:8080/actuator/health/readiness`.

### الأدوار

| الدور | يستطيع |
|---|---|
| `READER` | قراءة cairns والسلاسل والاستعلامات والبانين والمفاتيح ومستندات نقاط التحقق وactuator `info` |
| `ATTESTOR` | كل ما يستطيعه القارئ، إضافةً إلى إنشاء cairns وإلحاق الإفادات وتقديم نقاط التحقق وتشغيل التحقق |
| `ADMIN` | كل ما يستطيعه الـ attestor، إضافةً إلى تسجيل البانين والمفاتيح وتدويرها وسحبها، وإبطال cairns، وقراءة `/api/v1/admin/stats` ومقاييس actuator |

## مرجع الواجهة البرمجية

| الطريقة | المسار | الدور المطلوب | ملاحظات |
|---|---|---|---|
| `POST` | `/api/v1/auth/token` | لا ينطبق | بيانات العميل مقابل رمز JWT بصيغة HS256 صالح 15 دقيقة |
| `POST` | `/api/v1/cairns` | ATTESTOR | `201`، `Location`، `ETag: "v0"` |
| `GET` | `/api/v1/cairns` | READER | مرشحات `subject` و`digest` و`status`؛ و`page` و`size` |
| `GET` | `/api/v1/cairns/{id}` | READER | السلسلة كاملة؛ يدعم `If-None-Match` |
| `GET` | `/api/v1/cairns/{id}/attestations` | READER | السلسلة بصفحات |
| `POST` | `/api/v1/cairns/{id}/attestations` | ATTESTOR | يتطلب `If-Match`، ومظروفًا هجينًا من الإصدار 2 في الوضع الصارم |
| `POST` | `/api/v1/cairns/{id}/verify` | ATTESTOR | يعيد حساب السلسلة والتوقيعات ونقطة التحقق ويسجّل النتيجة |
| `GET` | `/api/v1/cairns/{id}/checkpoint` | READER | بيان نقطة التحقق التالية وبصمتها |
| `GET` | `/api/v1/cairns/{id}/checkpoints` | READER | نقاط التحقق المخزّنة |
| `POST` | `/api/v1/cairns/{id}/checkpoints` | ATTESTOR | يتحقق من نقطة تحقق موقّعة خارجيًا ويحفظها |
| `POST` | `/api/v1/cairns/{id}/revoke` | ADMIN | نهائي؛ يمنع أي إلحاق لاحق |
| `POST` | `/api/v1/builders` | ADMIN | تسجيل هوية باني |
| `POST` | `/api/v1/builders/{id}/keys` | ADMIN | تسجيل مفتاح بعد التحقق من إثبات حيازته |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/rotate` | ADMIN | تسجيل بديل وتقاعد المفتاح القديم |
| `POST` | `/api/v1/builders/{id}/keys/{keyId}/revoke` | ADMIN | سحب مفتاح؛ والبيانات التي تحمله تصبح غير موثوقة |
| `GET` | `/actuator/health`، `/actuator/info` | لا ينطبق | فحوص عامة |
| `GET` | `/actuator/prometheus`، `/actuator/metrics` | ADMIN | قياسات |
| `GET` | `/v3/api-docs`، `/swagger-ui/**` | لا ينطبق | OpenAPI 3 وواجهة Swagger |

الأخطاء بصيغة `application/problem+json` وتحمل `type` و`title` و`status` و`detail`
و`instance` و`correlationId`، مع `errors[]` لأخطاء التحقق. والعقد الكامل في
[`openapi.json`](openapi.json).

## البناء والاختبار

```sh
mvn -B clean verify
```

يشغّل البناء 191 اختبار وحدة وAPI، و3 اختبارات تكامل Testcontainers مقابل
`postgres:17-alpine`، واختبار خدمة PostgreSQL واحدًا يُتخطّى دون `CAIRN_IT_PG_URL`.
التشغيل الحالي وتفصيل الأصناف في [docs/ar/VERIFICATION.md](docs/ar/VERIFICATION.md).

## التوثيق

- [البنية](docs/ar/ARCHITECTURE.md): شكل التشغيل، ومسار الطلب، ونموذج البيانات، وصيغة
  السلسلة، والتزامن، والأمان، والرصد.
- [طبقة الثقة](docs/ar/TRUST.md): البيانات والمفاتيح وحالات الثقة وشرط نقطة التحقق
  وإلغاؤه الوحيد.
- [نموذج التهديد](docs/ar/THREAT-MODEL.md): ما يُكشف وما لا يُكشف، والخطر المتبقي من
  إعادة الصياغة الكاملة.
- [التحقق](docs/ar/VERIFICATION.md): تغطية الاختبارات ومتجهات التوقيع وCI.
- [التشغيل](docs/ar/OPERATIONS.md): الأهداف والإشارات وأنماط الفشل والإعدادات ودليل
  التشغيل.
- [سياسة الأمان](SECURITY.md)، و[سجل التغييرات](CHANGELOG.md)، و[الترخيص](LICENSE).

النسخ الإنجليزية: [README](README.md)، و[البنية](docs/ARCHITECTURE.md)،
و[الثقة](docs/TRUST.md)، و[نموذج التهديد](docs/THREAT-MODEL.md)،
و[التحقق](docs/VERIFICATION.md)، و[التشغيل](docs/OPERATIONS.md).

<p align="center"><picture><source media="(prefers-color-scheme: light)" srcset="assets/brand/lockup-horizontal-light.svg"><img src="assets/brand/lockup-horizontal-dark.svg" alt="Sifr" width="240"></picture><br><sub><a href="https://sifr.is-a.dev/p/cairn/">Cairn</a> · part of <a href="https://sifr.is-a.dev">Sifr</a> · <a href="assets/brand/README.md">Brand assets</a></sub></p>

## الترخيص

MIT. Copyright (c) 2026 Mohamed Salahy. راجع [LICENSE](LICENSE).

</div>
