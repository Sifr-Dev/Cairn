# التشغيل

**اللغات:** [English](../OPERATIONS.md) | العربية

هذا المستند مكتوب لمن يكون في نوبة الحراسة (on call) على نشرٍ لـ Cairn. وهو محدَّد
عمدًا في ما هو منفَّذ وما هو مجرد توصية.

## أهداف مستوى الخدمة

هذه أهداف لا نتائج مقيسة. لم يُشغَّل أي اختبار حمل على هذه الخدمة. راجع الحدود في
[ARCHITECTURE.md](ARCHITECTURE.md).

| SLI | الهدف | القياس |
|---|---|---|
| توافر القراءات (`GET /api/v1/cairns*`) | 99.9% من الطلبات غير 5xx على مدى 30 يومًا | `http_server_requests_seconds_count{status=~"5.."}` مقسومًا على الإجمالي |
| توافر الإلحاق | 99.5% غير 5xx، باستثناء أخطاء العميل 4xx | القياس السابق، مفلترًا على `POST /api/v1/cairns/**` |
| زمن استجابة القراءة | p99 أقل من 150 ms عند 50 طلبًا في الثانية لكل نسخة | هيستوغرام `http_server_requests_seconds` |
| زمن استجابة الإلحاق | p99 أقل من 300 ms عند 20 طلبًا في الثانية لكل نسخة | القياس السابق، على مسارات POST |
| زمن استجابة التحقق | p99 أقل من ثانية لسلاسل حتى 10,000 إفادة | `cairn_chain_verify_duration_seconds` |
| إنذار السلامة | صفر أحداث `outcome="chain_broken"` متسامَح بها دون إجراء مشغّل مطابق | `cairn_chain_verify_duration_seconds_count{outcome="chain_broken"}` |

سياسة ميزانية الأخطاء: إذا استُنفدت ميزانية الإلحاق على مدى 30 يومًا، جمّد تغييرات
المخطط غير العاجلة وأعطِ الأولوية لنمط الفشل الذي استهلكها.

## الإشارات

- **المقاييس** (`/actuator/prometheus`، للـ `ADMIN` فقط):
  - `http_server_requests_seconds`: زمن الاستجابة والحالة حسب المسار.
  - `cairn_chain_verifications_total`: جولات التحقق.
  - `cairn_chain_verify_duration_seconds{outcome}`: كلفة التحقق، حيث `outcome` إحدى
    `chain_intact` أو `chain_broken` أو `empty` أو `error`.
  - `cairn_attestations_appended_total` و`cairn_cairns_total`: حجم الكتابة. ويحذف
    Micrometer اللاحقة `created` في عرض Prometheus.
  - `hikaricp_connections_*`: تشبّع المجمّع. و`jvm_*`: الكومة وجمع القمامة.
- **السجلات**: ECS JSON على stdout (`CAIRN_LOG_FORMAT=ecs`). كل سجل طلب وكل استجابة
  problem يحملان `correlationId` من `X-Request-Id`، ويتحقق من مطابقته لـ
  `[A-Za-z0-9._-]{8,64}` وإلا يُولَّد من جديد. اربط السجلات بالتتبّعات عبر trace id.
- **التتبّعات**: OpenTelemetry عبر `spring-boot-starter-opentelemetry`. التصدير معطّل
  افتراضيًا؛ اضبط `CAIRN_OTLP_ENABLED=true` و`OTEL_EXPORTER_OTLP_ENDPOINT`. وأخذ
  العينات 10 بالمئة افتراضيًا (`CAIRN_TRACE_SAMPLE`).
- **الصحة**: `/actuator/health/liveness` و`/actuator/health/readiness`. الجاهزية تشمل
  قاعدة البيانات. و`show-details` قيمته `never` في profile `prod`.

## أنماط الفشل

| الفشل | العرض | الكشف | الاستجابة |
|---|---|---|---|
| قاعدة البيانات غير قابلة للوصول | الجاهزية DOWN، الإلحاق 500، القراءات 500 | فحص الجاهزية، `hikaricp_connections_acquire_seconds` | بدّل إلى primary آخر؛ لا تحمل الخدمة حالة محلية تُسوّى |
| استنفاد مجمّع الاتصالات | ارتفاع p99، أخطاء `connection-timeout` | `hikaricp_connections_pending` أكبر من صفر | ارفع `CAIRN_DB_POOL_SIZE` فقط بعد فحص زمن الاستعلام؛ وإلا وسّع النسخ |
| التحقق يعيد `CHAIN_BROKEN` | استجابة 200 مع إخفاقات، وحالة الـ cairn `FAILED` | إنذار على أي `outcome="chain_broken"` | تعامل معه كحادثة سلامة: أوقف الإلحاق بذلك الـ cairn، وخذ لقطة للصفّ وأثر التدقيق، ولا تصلح التجزئات |
| التحقق يعيد أدلة غير موثوقة | `signatureState=SIGNATURE_INVALID` أو حالة نقطة تحقق غير `CHECKPOINT_VERIFIED`، والحالة `FAILED` | `signatureFailures[]` في استجابة التحقق | تحقق هل سُحب مفتاح أو تقادمت نقطة تحقق قبل لمس قاعدة البيانات؛ فكلتاهما حالة عادية لا فساد |
| رفض الإلحاق بـ `422` | `signatureStatus` يشرح السبب (`STRIPPED_HYBRID`، `UNKNOWN_ALGORITHM`، `INVALID_ML_DSA`، `REVOKED_KEY`، `KEY_RETIRED`، `PAYLOAD_DIGEST_MISMATCH`) | معدل أخطاء العميل على POST attestations | المنتج يوقّع بيانًا خطأ، أو يحمل مفتاحًا متقادمًا، أو لا يوقّع أصلًا؛ والسجل لا يسيء التصرف |
| تعارض إلحاق متزامن | 412 على `If-Match`، أو 409 عند سباق القفل المتفائل | معدل أخطاء العميل على POST attestations | متوقع تحت التنازع؛ يعيد العملاء قراءة ETag ويحاولون مجددًا. الارتفاع المستمر يعني منتجًا لا يحترم ETags |
| cairn مُبطَل يتلقى إلحاقًا | 409 `invalid-state` | معدل أخطاء العميل | متوقع؛ يجب أن يتوقف المنتجون بعد الإبطال |
| تشبّع محدِّد المعدل | 429 مع `Retry-After` | معدل 429 حسب principal | لكل نسخة بحكم التصميم؛ وسّع أفقيًا أو انقل التحديد إلى البوابة |
| تدوير سرّ JWT | كل الطلبات 401 بعد النشر | ارتفاع 401 بعد الطرح مباشرة | دوّر المُصدِر والمدقّقات معًا؛ عمر الرموز 15 دقيقة |
| امتلاء قرص PostgreSQL | فشل الكتابات، وقد تنجح القراءات | إنذارات قاعدة البيانات | حرّر مساحة؛ نمو WAL هو السبب المعتاد |
| تحقق بطيء على سلسلة طويلة جدًا | `cairn_chain_verify_duration_seconds` مرتفع | المقياس | التحقق O(n) ويعمل تزامنيًا؛ حدّد طول السلسلة تشغيليًا أو انقله إلى معالجة غير متزامنة للحالات الشاذة |

## دليل التشغيل

افحص الخدمة:

```sh
curl -fsS http://HOST:8080/actuator/health/readiness
curl -fsS -H "Authorization: Bearer $ADMIN_TOKEN" http://HOST:8080/actuator/prometheus | \
  grep -E 'cairn_chain_verifications_total|cairn_attestations_appended_total'
```

افحص cairn واحدًا بعد إنذار سلامة:

```sh
curl -s -H "Authorization: Bearer $TOKEN" http://HOST:8080/api/v1/cairns/$ID | jq
curl -s -X POST -H "Authorization: Bearer $TOKEN" http://HOST:8080/api/v1/cairns/$ID/verify | jq
```

قبل أي تدخل يدوي في قاعدة البيانات، خذ لقطة للصفوف المتأثرة:

```sql
SELECT * FROM cairn WHERE id = :id;
SELECT * FROM attestation WHERE cairn_id = :id ORDER BY seq_no;
```

لا تحدّث `payload_json` أو `entry_hash` أو `head_hash` لتمرير التحقق. التحقق الفاشل
هو المنتج يعمل؛ وإعادة كتابته تدمّر الدليل.

النسخ الاحتياطية: استخدم `pg_dump` أو نسخًا فيزيائية لقاعدة البيانات كاملة. استعادة
جدول جزئي تكسر قيود المفتاح الأجنبي والفرادة؛ استعد قاعدة البيانات كوحدة. ترحيلات
Flyway إلى الأمام فقط ولا توجد ترحيلات عكسية، لذا التراجع استعادةٌ لا تخفيض للمخطط.

## السعة

- القراءات عمليات بحث عن صف واحد مع مسح مرتّب واحد لجدول `attestation` حسب
  `(cairn_id, seq_no)`. والفهارس في ترحيلات Flyway تغطي هذه المسارات.
- التحقق O(n) من عمل SHA-256 في خيط الطلب، إضافةً إلى عمليتي مفتاح عام لكل إفادة
  موقّعة وعملية واحدة لآخر نقطة تحقق. التحقق من ML-DSA-65 هو الجزء المكلف، فالسلسلة
  الموقّعة كاملةً تكلف أكثر من القديمة. وحجم الحمولة (64 KiB لكل predicate) لا يحدّها،
  بل عدد الإفادات.
- `GET /cairns/{id}` يعيد السلسلة كاملة. والـ cairn الذي يحمل آلاف الإفادات ينتج
  استجابة كبيرة؛ استخدم endpoint `/attestations` بصفحات للسلاسل الكبيرة واعتبر هذا
  قيدًا معروفًا في الـ API.
- الخدمة بلا حالة عدا محدِّد المعدل في الذاكرة، لذا التوسّع الأفقي آمن من ناحية
  الصحة. تذكّر أن حدود المعدل تتضاعف لكل نسخة.

## عمليات الأمان

- **الأسرار**: `CAIRN_JWT_SECRET` (32 بايت أو أكثر)، وأسرار العملاء، وكلمة مرور قاعدة
  البيانات. profile `prod` يفشل سريعًا إذا كانت قيم التطوير المنشورة ما زالت مستخدمة.
- **مفاتيح البانين**: يحفظ السجل المفاتيح العامة فقط. المفاتيح الخاصة والتوقيع وتوليد
  nonce تبقى عند المنتج. سجّل المفتاح بإثبات حيازة
  (`POST /api/v1/builders/{id}/keys`)، ودوّر عبر endpoint التدوير حتى يصبح القديم
  `RETIRED` لا محذوفًا، واسحب المفتاح عند احتمال اختراقه: عندها تُعرض كل البيانات التي
  تحمله كـ `REVOKED_KEY` دون إعادة كتابة أي صف.
- **وضع الثقة**: `cairn.trust.mode` قيمته `STRICT` افتراضيًا. استخدم `LEGACY` كنافذة
  ترحيل محدودة للمنتجين الذين ما زالوا يرسلون مظاريف الإصدار 1. وهي لا تجعل ذلك الصفّ
  موثوقًا أبدًا.
- **نقاط التحقق**: احفظ مفتاح نقطة التحقق خارج السجل، واحفظ نقطة التحقق الموقّعة حيث
  لا يستطيع السجل إعادة كتابتها. نقطة تحقق محفوظة في القاعدة نفسها لا تحمي من شيء.
  والتقديم فريد لكل تسلسل والرأس المتقادم يُرفض، لذا أعد نقطة التحقق بعد كل إلحاق تريد
  تغطيته. وشرط نقطة التحقق وإلغاؤه الوحيد معرَّفان في [TRUST.md](TRUST.md).
- **تدوير المفاتيح**: دوّر أسرار العملاء بإضافة السرّ الجديد إلى قائمة العملاء، ثم
  تدوير النشر، ثم إزالة القيمة القديمة. رموز JWT قصيرة العمر، لذا لا حاجة إلى قائمة
  منع؛ وتقليل `cairn.security.jwt.ttl` يقصّر نافذة التداخل.
- **TLS**: أنهِ TLS عند وكيل عكسي أو ingress. اضبط
  `CAIRN_TRUST_FORWARDED_HEADERS=true` فقط خلف وكيل تتحكم به، وإلا فقد يعتمد محدِّد
  المعدل على ترويسة قابلة للتزييف.
- **CSRF**: معطّل لأن الـ API بلا حالة ويعتمد bearer فقط. لا تضف مصادقة بالكوكيز دون
  إعادة تفعيله.
- **Swagger UI** عام افتراضيًا. عطّل springdoc في الإنتاج إذا كان سطح الـ API يجب ألا
  يكون قابلًا للاستكشاف.

## الإعدادات

كل الإعدادات تُمرَّر عبر متغيرات البيئة. profile `prod` لا يوفّر قيمًا افتراضية
للأسرار ويرفض الإقلاع بدونها.

| المتغير | الافتراضي (profile local أو الأساس) | الغرض |
|---|---|---|
| `CAIRN_DB_URL` | `jdbc:postgresql://localhost:5432/cairn` | عنوان JDBC |
| `CAIRN_DB_USER` | `cairn` | مستخدم قاعدة البيانات |
| `CAIRN_DB_PASSWORD` | `cairn` | كلمة مرور قاعدة البيانات، إلزامية في `prod` |
| `CAIRN_DB_POOL_SIZE` | `10` (`20` في `prod`) | أقصى حجم لمجمّع Hikari |
| `CAIRN_PORT` | `8080` | منفذ HTTP |
| `CAIRN_JWT_SECRET` | قيمة تطويرية | مفتاح توقيع HS256، 32 بايت أو أكثر، إلزامي في `prod` |
| `CAIRN_JWT_ISSUER` | `cairn` | قيمة `iss` التي تُتحقَّق |
| `CAIRN_READER_ID` / `CAIRN_READER_SECRET` | `cairn-reader` / `reader-dev-secret` | عميل reader |
| `CAIRN_ATTESTOR_ID` / `CAIRN_ATTESTOR_SECRET` | `cairn-attestor` / `attestor-dev-secret` | عميل attestor |
| `CAIRN_ADMIN_ID` / `CAIRN_ADMIN_SECRET` | `cairn-admin` / `admin-dev-secret` | عميل admin |
| `CAIRN_RATE_LIMIT_PER_MINUTE` | `120` | طلبات لكل principal في الدقيقة |
| `CAIRN_RATE_LIMIT_BURST` | `120` | حجم الانفجار |
| `CAIRN_TRUST_MODE` | `STRICT` | `STRICT` يرفض الإلحاق غير الموقّع ومظاريف الإصدار 1، و`LEGACY` نافذة الترحيل |
| `CAIRN_REQUIRE_CHECKPOINT` | `true` | شرط نقطة التحقق للوصول إلى `TRUSTED`؛ راجع [TRUST.md](TRUST.md) |
| `CAIRN_TRUST_FORWARDED_HEADERS` | `false` (`true` في compose) | الثقة بترويسات `X-Forwarded-*` خلف وكيل |
| `CAIRN_CORS_ORIGINS` | فارغ | أصول CORS المسموحة مفصولة بفواصل |
| `CAIRN_TRACE_SAMPLE` | `0.1` | نسبة أخذ عينات التتبّع |
| `CAIRN_OTLP_ENABLED` | `false` (`true` في `prod`) | تصدير OTLP |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | عنوان مجمّع OTLP |
| `CAIRN_LOG_FORMAT` | `ecs` | صيغة سجل الكونسول |
| `CAIRN_VERSION` / `CAIRN_GIT_COMMIT` | `0.1.1` / `unknown` | قيم يعرضها actuator `info` |

TTL للـ JWT مضبوط في `application.yml` على `15m`. والتحقق من Flyway مفعّل عند
الترحيل، و`ddl-auto: validate` يعني أن Hibernate لا ينشئ المخطط.

## استكشاف الأخطاء

| العرض | السبب المحتمل | المعالجة |
|---|---|---|
| 401 من `/api/v1/auth/token` | `clientId` أو `clientSecret` خطأ، أو عميل تطويري مع profile `prod` | استخدم عميلًا مضبوطًا في `cairn.security.clients` |
| 401 على كل الطلبات بعد النشر | تبديل `CAIRN_JWT_SECRET` دون إعادة إصدار الرموز | أعد إصدار الرموز؛ عمرها 15 دقيقة فقط |
| الخدمة ترفض الإقلاع في `prod` | أسرار تطويرية أو مفقودة | اضبط كل متغيرات `.env.example`؛ `ProductionSafetyCheck` يشرح الحقل الناقص |
| فشل Flyway عند الإقلاع | مخطط قاعدة البيانات لا يطابق الترحيلات | لا تعدّل `ddl-auto`؛ طابق `V1__initial_schema.sql` و`V2__trusted_provenance.sql` أو استعد نسخة متسقة |
| 422 مع `signatureStatus` | المنتج يوقّع بيانًا مختلفًا، أو بمفتاح مسحوب أو متقاعد، أو لا يرسل المكوّنين | صحّح البيان أو المفتاح. `STRIPPED_HYBRID` يعني مكوّنًا ناقصًا، و`PAYLOAD_DIGEST_MISMATCH` يعني أن الـ note أو الـ predicate أو الـ kind أو الـ builder لا يطابق ما وُقّع |
| 409 `duplicate-builder` أو `409 duplicate-key` | الاسم أو `keyId` مسجّل مسبقًا | استخدم الاسم أو المعرّف القائم أو اختر آخر |
| 428 Precondition Required | إلحاق بلا `If-Match` | أرسل ETag الحالي من `GET` أو من استجابة الإنشاء أو التحقق |
| 412 Precondition Failed | ETag قديم | اقرأ ETag الحالي من ترويسة الاستجابة وأعد المحاولة |
| 409 `invalid-state` | الـ cairn مُبطَل | الإبطال نهائي؛ أنشئ cairn جديدًا |
| 409 `duplicate-cairn` | وجود `(subject, subjectDigest)` مسبقًا | استخدم الـ cairn القائم أو غيّر الـ digest |
| 413 Payload Too Large | الحمولة القانونية تتجاوز 64 KiB | قلّل الـ predicate أو قسّمه |
| 429 Too Many Requests | تجاوز حد 120 في الدقيقة لكل principal | انتظر `Retry-After` أو ارفع الحد أو انشر نسخًا |
| 404 لمعرّف cairn | UUID غير موجود أو خطأ في الصيغة | تحقق من الـ UUID |
| 400 مع `errors[]` | فشل تحقق (subject ليس URI، digest ليس `sha256:` مع 64 hex، note أطول من 2,000 حرف) | صحّح الحقول المشار إليها |
| بطء `GET /api/v1/cairns/{id}` | السلسلة كاملة تُعاد في استجابة واحدة | استخدم `/attestations` بصفحات للسلاسل الكبيرة |
| فقدان البيانات في `local` | H2 في الذاكرة | استخدم PostgreSQL للاستمرارية |
| اختبارات التكامل متخطّاة | Docker غير متاح | شغّل PostgreSQL واضبط `CAIRN_IT_PG_*` أو استخدم CI |
| `address already in use` | المنفذ 8080 مشغول | غيّر `CAIRN_PORT` أو مرّر `--server.port` |
| Swagger متاح للعامة | السلوك الافتراضي | عطّل springdoc في الإنتاج إن لزم |

## قائمة التحقق للنشر

1. قاعدة البيانات قابلة للوصول، والبيانات الاعتمادية مقدَّمة، و`validate` في Flyway
   ينجح عند الإقلاع.
2. profile `prod` فعّال؛ يفشل الإقلاع إذا كانت الأسرار افتراضية
   (`ProductionSafetyCheck`).
3. فحص الجاهزية موصول بـ `/actuator/health/readiness`، وliveness بـ
   `/actuator/health/liveness` مع حدّ فشل أعلى من الجاهزية.
4. شحن السجلات يفكّ ECS JSON؛ و`correlationId` مفهرس.
5. عنوان OTLP مضبوط إن كان التتبّع مطلوبًا؛ وإلا يُترك التصدير معطّلًا.
6. وضع الثقة محدَّد، ومفاتيح البانين مسجّلة للمنتجين الذين سيوقّعون، ومفتاح نقطة
   تحقق مهيَّأ خارج السجل.
7. إنذار على `outcome="chain_broken"`، وعلى التحقق غير الموثوق، وتذبذب الجاهزية،
   ومعدل 5xx، وتشبّع المجمّع.
8. التحقق من النسخ الاحتياطية باستعادة فعلية، لا بنجاح dump فقط.
