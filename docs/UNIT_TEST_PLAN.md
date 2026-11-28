# TicketFlow — Fase 1: Plan de Pruebas Unitarias y Revisión Defensiva

Este documento constituye el entregable único de la **Fase 1** para **TicketFlow**. Contiene el inventario técnico real del proyecto Gradle, la evaluación de sugerencias arquitectónicas, el diseño de casos de prueba unitarias e integración (`P0` / `P1` / `P2`), la auditoría defensiva con evidencia exacta de archivo/símbolo/línea y la propuesta ordenada de un primer lote de implementación.

> **Estado de ejecución en esta fase**: Solo se diseñó el plan y se inspeccionó el código fuente actual. **No se modificó código productivo, reglas desplegadas, dependencias ni configuración externa, y no se ejecutaron suites de pruebas nuevas.**

---

## 1. Inventario del proyecto, Gradle y evaluación de sugerencias

### 1.1 Módulos y configuración Gradle real

- **Proyecto raíz**: `settings.gradle.kts` (`rootProject.name = "TicketFlow"`, único módulo `include(":app")`).
- **Build raíz** (`build.gradle.kts`): declara plugins `android.application`, `kotlin.compose`, `google.devtools.ksp`, `secrets` y `google.services` (`apply false`).
- **Módulo `:app`** (`app/build.gradle.kts`):
  - `namespace = "com.example"`, `applicationId = "com.aistudio.ticketflow.mrxqkp"`
  - `compileSdk = 36` (`minorApiLevel = 1`), `minSdk = 24`, `targetSdk = 36`
  - `JavaVersion.VERSION_11`, `buildFeatures { compose = true; buildConfig = true }`
  - `testOptions.unitTests.isIncludeAndroidResources = true` (habilitado para Robolectric y recursos XML)
  - `secrets` configurado sobre `.env` y `.env.example` (`.env.example` documenta que no se empaqueta `GEMINI_API_KEY` en el cliente).
- **Propiedades Gradle** (`gradle.properties`): `org.gradle.jvmargs=-Xmx4g`, `org.gradle.parallel=true`, `org.gradle.caching=true`, `org.gradle.configuration-cache=true`, `kotlin.compiler.execution.strategy=in-process`.
- **Catálogo de versiones** (`gradle/libs.versions.toml`):
  - AGP `9.1.1`, Kotlin `2.4.21`, KSP `2.3.5`, Compose BOM `2024.09.00`
  - Room `2.7.0` (`room-runtime`, `room-ktx`, `room-compiler` vía `ksp`)
  - Firebase BOM `35.1.0` (`firebase-ai`, `firebase-firestore`, `firebase-auth`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`)
  - Credential Manager `1.5.0`, `googleid = "1.1.1"`, CameraX `1.5.0`, Coil `2.7.0`, Navigation Compose `2.8.9`
  - Testing: JUnit `4.13.2`, `androidx.test.core = "1.6.1"`, `androidx.test.ext:junit = "1.3.0"`, `kotlinx-coroutines-test = "1.10.2"`, `robolectric = "4.16.1"`, `androidx.compose.ui.test.junit4` (BOM), `espresso-core = "3.7.0"`, `androidx.test.runner = "1.6.2"`.

### 1.2 Fuentes de pruebas existentes

| Ámbito | Archivo | Estado actual |
| :--- | :--- | :--- |
| **JVM unitario** | `app/src/test/java/com/example/ExampleUnitTest.kt` | Plantilla (`addition_isCorrect()`). |
| **JVM + Android / Robolectric** | `app/src/test/java/com/example/ExampleRobolectricTest.kt` | Plantilla (`@Config(sdk = [36])`); desactualizada: espera `"My Application"` en línea 19, mientras `app/src/main/res/values/strings.xml` ya define `"TicketFlow"`. |
| **Instrumentado** | `app/src/androidTest/java/com/example/ExampleInstrumentedTest.kt` | Plantilla (`useAppContext()`). No ejecutable en este entorno (sin emulador/ADB). |
| **Reglas Firestore** | `firestore.test.js` + `firebase.json` | 4 pruebas con `@firebase/rules-unit-testing` + `node:test` para emulador local `127.0.0.1:8085`. |
| **QA Manual** | `docs/TESTING_PLAN.md` | 20 casos manuales (`TC-01` a `TC-20`) cubriendo escaneo IA, carga manual, offline Room, sync Firestore, tema oscuro y CSV. |

### 1.3 Dependencias clave (activas vs comentadas en `app/build.gradle.kts`)

- **Activas en producción**: Compose (`ui`, `material3`, `material-icons-extended`), `navigation-compose`, `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`, `room-runtime`, `room-ktx` + `ksp(libs.androidx.room.compiler)`, `camera-camera2`, `camera-core`, `camera-lifecycle`, `camera-view`, `coil-compose`, `firebase-ai`, `firebase-firestore`, `firebase-auth`, `androidx.credentials`, `androidx.credentials.play.services`, `googleid`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`.
- **Activas sin uso directo observado en `app/src/main/java`** *(candidatas a revisar/limpiar en fases posteriores, sin tocar ahora)*: `retrofit`, `converter-moshi`, `moshi-kotlin`, `ksp(libs.moshi.kotlin.codegen)`, `okhttp`, `logging-interceptor`.
- **Comentadas**: `accompanist-permissions`, `androidx-datastore-preferences`, `play-services-location`.
- **Activas de pruebas**: `junit`, `androidx.junit`, `androidx.core`, `kotlinx.coroutines.test`, `robolectric`, `androidx.compose.ui.test.junit4` (`testImplementation` y `androidTestImplementation`), `espresso-core`, `androidx.runner`, `debugImplementation(ui-test-manifest)`.

### 1.4 Tareas reales de Gradle verificadas (`gradle tasks --group="verification"`)

- **Pruebas unitarias / Robolectric JVM**: `testDebugUnitTest`, `test`
- **Lint y verificación general**: `lintDebug`, `lintRelease`, `lintVitalRelease`, `lint`, `check`, `checkJetifier`, `updateLintBaseline`
- **Instrumentadas (requieren dispositivo/emulador conectado)**: `connectedDebugAndroidTest`, `connectedAndroidTest`, `connectedCheck`, `deviceAndroidTest`, `deviceCheck`
- **Compilación**: `assembleDebug` (nota: siempre usar `gradle` en este entorno, nunca `./gradlew`).

### 1.5 Evaluación de sugerencias visibles

| Sugerencia visible | Decisión | Justificación con rutas y símbolos existentes |
| :--- | :--- | :--- |
| **«Add AI capabilities and integrations»** | **Descartar (ya implementada; solo endurecer y testear)** | La integración real de IA multimodal ya existe mediante **Firebase AI Logic** en `app/src/main/java/com/example/data/repository/ReceiptAiRepository.kt` (`ReceiptAiRepository.analyzeReceipt`, modelo `"gemini-3.8-flash"` con `Schema.obj`), respaldada por `libs.firebase.ai` en `app/build.gradle.kts` (línea 110) y protegida por `configureAppCheck` (`app/src/main/java/com/example/core/AppCheckHelper.kt`) invocado en `MainActivity.onCreate` (`app/src/main/java/com/example/MainActivity.kt`, línea 15). Añadir otra librería o SDK de IA duplicaría el cliente e introduciría riesgo de llaves expuestas. |
| **«Configurar Room DAO»** | **Descartar duplicado; Ajustar solo si se aprovecha `Receipt`** | Ya existe el DAO operativo `LocalExpenseDao` y su entidad `LocalExpenseEntity` (`app/src/main/java/com/example/data/local/LocalExpenseDatabase.kt`, líneas 22–104), conectado a `TicketFlowDatabase` (líneas 106–160) y consumido por `ExpenseRepository`, `LocalExpenseRepository` y `AuthenticatedShell`. **Observación**: existe una entidad secundaria `Receipt` (`app/src/main/java/com/example/data/local/Receipt.kt`, tabla `receipts`, registrada en `TicketFlowDatabase` v3) que actualmente **no tiene DAO ni consumidores**; en lugar de configurar un DAO paralelo para gastos, debe decidirse si `receipts` tendrá `ReceiptDao` propio o si se consolidará en una fase posterior. |
| **«Implementar Database Manager»** | **Descartar** | Ya existen la instancia singleton `TicketFlowDatabase.getInstance(context)` (`LocalExpenseDatabase.kt`, líneas 129–158, con `MIGRATION_1_2` y `MIGRATION_2_3`), la abstracción `ExpenseStore` (`app/src/main/java/com/example/data/repository/ExpenseStore.kt`, líneas 17–29) y las dos implementaciones reales `ExpenseRepository` (staging Room + sincronización Firestore con `syncMutex`) y `LocalExpenseRepository` (`app/src/main/java/com/example/data/local/LocalExpenseRepository.kt`). Introducir un "Database Manager" adicional duplicaría repositorios y rompería la consistencia de `syncStatus`. |

---

## 2. Matriz de casos de prueba (P0 / P1 / P2) y clasificación por capa

> **Nota de contexto**: Los casos manuales `TC-01` a `TC-20` de `docs/TESTING_PLAN.md` cubren la interacción física de cámara/galería y UI visual; los casos unitarios y de integración abajo complementan y verifican de forma determinista la lógica subyacente. Se incorpora el comportamiento observado en UI: **`12,50` se guarda como `12.50`** (`ScanAndReviewSheet.kt`, línea 738) y **el comercio vacío se rechaza** (`ScanAndReviewSheet.kt`, líneas 744–746; `ExpenseStore.kt`, línea 50).

### 2.1 Casos P0 (Críticos — Lógica de negocio, IA, ViewModel, Staging e Idempotencia)

| ID | Capa / Función real | Precondición | Entradas sintéticas | Resultado esperado |
| :--- | :--- | :--- | :--- | :--- |
| **UT-01** | JVM — `ExpenseDataSupport.validateAndNormalize` (`ExpenseStore.kt:48`) | Ninguna (objeto puro). | `merchantName = "   "`, `totalAmount = 12.50`, `receiptDate = "2026-11-28"`. | Lanza `IllegalArgumentException` con `"Ingresa el nombre del comercio o proveedor."` (comercio vacío rechazado). |
| **UT-02** | Robolectric Compose — `ReceiptReviewForm` (`ScanAndReviewSheet.kt:737-776`) | Composable montado con borrador manual. | `form_merchant_input = ""`, `form_total_input = "12,50"`, pulsar `form_save_button`. Luego escribir `"Ferretería Test"` y volver a pulsar `form_save_button`. | 1) Comercio vacío bloquea `onSave` y muestra `"Ingresa el nombre del comercio."`.<br>2) Al rellenar comercio, `onSave` recibe `totalAmount == 12.5` (`12,50` normalizado a `12.50`). |
| **UT-03** | JVM — `ExpenseDataSupport.validateAndNormalize` (`ExpenseStore.kt:52-60, 83-85, 153`) | Ninguna. | `totalAmount = 12.505`, `taxAmount = 2.004`, `subtotalAmount = 10.501`; y casos límite `-0.01` y `10_000_000.01`. | Redondeo exacto a 2 decimales (`12.51`, `2.0`, `10.5`); valores `< 0` o `> 10_000_000` lanzan `IllegalArgumentException`. *(Nota: evaluar `BigDecimal` si se exige precisión contable estricta sin error binario IEEE 754).* |
| **UT-04** | JVM — `ExpenseDataSupport.validateAndNormalize` (`ExpenseStore.kt:62-72`) | Ninguna. | Monedas: `""`, `" mxn "`, `"us1"`, `"ab"`; Fechas: `"2026-11-28"`, `"28-11-2026"`, `"2026-2-8"`. | `""` -> `"USD"`; `" mxn "` -> `"MXN"`; `"us1"` -> `"US"` -> rechaza (`length < 3`); `"2026-11-28"` -> `monthKey = "2026-11"`; fechas malformadas rechazadas. |
| **UT-05** | JVM — `ExpenseDataSupport.validateAndNormalize` (`ExpenseStore.kt:74-80`) | Ninguna. | `lineItemsSummary` con 30 ítems (incluyendo `"   "` vacíos y uno de 150 chars); `projectTag` de 80 chars; `notes` de 600 chars. | Filtra vacíos, recorta cada ítem a 120 chars, conserva máximo **25 conceptos**; `projectTag` truncado a 60; `notes` truncado a 500 (o `null` si blank). |
| **UT-06** | JVM — `ReceiptAiRepository.parseReceiptJson` (`ReceiptAiRepository.kt:140-195`)* | Método extraído como `internal` o en parser dedicado para prueba pura sin red. | JSON válido completo; JSON con `merchantName = ""`, `receiptDate = "invalida"`, `currency = "$"`, `totalAmount = -5.0`, `category = "DESCONOCIDA"`, 30 `lineItems`. | 1) JSON válido mapea `ExpenseSource.AI_SCAN`, campos y conceptos.<br>2) Caso degenerado aplica fallbacks seguros: `"Comercio detectado"`, `fallbackDate`, `"USD"`, `0.0`, `ExpenseCategory.OTHER`, máximo 25 ítems. |
| **UT-07** | JVM — `ExpensesViewModel` (`ExpensesViewModel.kt:74-188, 289-334`) | `FakeExpenseStore` + `MainDispatcherRule` (`Unconfined/StandardTestDispatcher`). | Flujo emite lista de 2 gastos -> `saveExpense(draft, null, null)` -> fallo de store -> `saveExpense` exitoso -> `deleteExpense(id)`. | `viewData.uiState` pasa de `Loading` a `Success`; en fallo `scanState` regresa a `Reviewing` y emite evento de error; en éxito `scanState = Idle` y emite `"Gasto guardado"`; `deleteExpense` limpia `selectedExpense` si coincide. |
| **UT-08** | JVM — `ExpensesViewModel.syncPendingNow` y `buildSummary` / filtros (`ExpensesViewModel.kt:123-188, 358-389`) | `FakeExpenseStore` con latencia controlada en `syncPending`. | Invocar `syncPendingNow(silent = false)` dos veces concurrentes; aplicar filtros `monthKey`, `category`, `onlyDeductible`, `searchQuery`. | La segunda llamada no reentra mientras `_isSyncing.value == true`; `summary` calcula `totalSpent`, `totalTax`, `deductibleTotal`, `primaryCurrency` y `fraction` únicamente sobre `filteredExpenses`. |
| **UT-09** | JVM/Robolectric — `TicketFlowApp` / `ExpensesViewModel` cambio de sesión (`TicketFlowApp.kt:153-200`, `ExpenseRepository.kt:48-55`) | Sesiones simuladas `user_A`, `user_B` y `local_test_user`. | Crear registro en `user_A`, cambiar `sessionKey` a `user_B` o intentar `addExpense("user_B", ...)` con `auth.currentUser?.uid == "user_A"`. | `ExpenseRepository.requireUserId` rechaza desajuste de UID; `LocalExpenseDao` solo expone registros cuyo `userId` coincide con la sesión activa. |
| **UT-10** | JVM/Robolectric — `ExpenseRepository` idempotencia y cola Room (`ExpenseRepository.kt:99-245, 253-296`) | `LocalExpenseDao` en memoria (Robolectric) + `FirebaseFirestore` mock/emulador o fake de capa. | `addExpense` con fallo de red -> `syncPending` exitoso -> `updateExpense` sobre `PENDING_CREATE` -> `deleteExpense` sobre `PENDING_CREATE`. | `addExpense` genera un único UUID persistido en Room como `PENDING_CREATE` y reintenta sobre `.document(id)` sin duplicar; editar un `PENDING_CREATE` conserva `PENDING_CREATE`; borrar un `PENDING_CREATE` elimina la fila local sin llamar a Firestore; `reconcileRemoteSnapshot` no pisa filas `PENDING_*`. |

*\*Nota de testabilidad (UT-06): en Fase 2 bastará extraer `parseReceiptJson` a un objeto/método `internal` sin cambiar comportamiento.*

### 2.2 Casos P1 (Altos — Room/Migraciones, CSV, Formateo y Modelos)

| ID | Capa / Función real | Precondición | Entradas sintéticas | Resultado esperado |
| :--- | :--- | :--- | :--- | :--- |
| **UT-11** | Robolectric / Room — `TicketFlowDatabase` (`LocalExpenseDatabase.kt:77-160`, `Receipt.kt`) | Contexto Robolectric con `Room.inMemoryDatabaseBuilder` y prueba de migración SQLite v1 -> v2 -> v3. | Insertar fila en esquema v1 (`local_expenses` sin `syncStatus`), migrar con `MIGRATION_1_2` y `MIGRATION_2_3`, consultar `observeVisibleExpenses`, `observePendingSyncCount` y tabla `receipts`. | `syncStatus` toma `'SYNCED'`, `PENDING_DELETE` queda excluido de `observeVisibleExpenses`, `observePendingSyncCount` cuenta solo `syncStatus != 'SYNCED'` por `userId`, y la tabla `receipts` existe con columnas exactas. |
| **UT-12** | Robolectric — `ExpenseDataSupport.exportToCsv` (`ExpenseStore.kt:98-151`) y `ExpensesViewModel.exportCsv` | Contexto Robolectric con `FileProvider` configurado en manifest. | Lista vacía; lista con comas, comillas dobles, saltos `\n` y payload de fórmula (`=1+1`, `+SUM(...)`). | Lista vacía emite aviso sin crear archivo; lista válida genera CSV UTF-8 con BOM `\uFEFF`, decimales con punto (`Locale.US`), `Uri` `content://.../ticketflow_gastos_*.csv`, y tras aplicar la corrección defensiva neutraliza prefijos de fórmula. |
| **UT-13** | JVM — `FormattingUtils.kt` y `Expense.kt` (`SyncStatus`, `ExpenseCategory`, `ExpenseSource`) | Ninguna. | `formatCurrency(12.5, "MXN")`, `formatCurrency(10.0, "INVALID")`, `formatMonthLabel("ALL")`, `formatMonthLabel("2026-11")`, `fromRaw("ai_scan")`, `fromRaw(null)`. | Formateo resiliente con fallback a `"INVALID 10.00"` sin excepción; `"ALL"` -> `"Todo el historial"`; enums insensibles a mayúsculas con fallback seguro (`OTHER`, `MANUAL`, `SYNCED`). |

### 2.3 Casos P2 (Complementarios — Reglas Firestore y Paridad con QA Manual)

| ID | Capa / Función real | Precondición | Entradas sintéticas | Resultado esperado |
| :--- | :--- | :--- | :--- | :--- |
| **UT-14** | Firebase Emulator Suite (`firestore.test.js` + `firestore.rules`) | Emulador Firestore ejecutándose en `127.0.0.1:8085`. | Ampliar pruebas con: `expenseId` inválido (`"a/b"` o `".."`), `totalAmount > 10_000_000`, `projectTag.length == 61`, `notes.length == 501`, `lineItemsSummary.length == 26`, `update` mutando `userId` o `source`, y `monthKey` inconsistente con `receiptDate`. | Todas las escrituras fuera de contrato deben ser rechazadas (`assertFails`); owner válido con payload exacto debe pasar (`assertSucceeds`). |
| **UT-15** | Robolectric Compose — Flujos de UI críticos (`AuthScreen`, `ScanAndReviewSheet`, `TicketFlowApp`) | `createComposeRule()` en Robolectric (`@Config(sdk = [36])`). | Renderizar `AuthScreen` y pulsar `local_test_login_button`; renderizar `TicketFlowApp` con `pendingSyncCount = 2` y verificar `pending_sync_banner` + `sync_now_button`. | Botón de prueba local dispara callback; banner de Room muestra conteo correcto y dispara `syncPendingNow` al pulsar `Sincronizar`. |

### 2.4 Clasificación por entorno de ejecución y comandos reales

| Categoría | Qué cubre | Entorno disponible aquí | Comando real en el proyecto |
| :--- | :--- | :--- | :--- |
| **Pruebas JVM puras + Robolectric** | `ExpenseDataSupport`, parser IA, `ExpensesViewModel`, `FormattingUtils`, Room in-memory/migraciones y Compose UI tests con fakes. | **Sí (ejecutable localmente en JVM)** | `gradle :app:testDebugUnitTest` |
| **Room / Migraciones instrumentadas** | Ejecución en SQLite real de Android API dispositivo (`MigrationTestHelper` en `androidTest`). | **No (sin emulador/ADB)** | `gradle :app:connectedDebugAndroidTest` *(solo en entorno con emulador/dispositivo)* |
| **Reglas Firestore (`@firebase/rules-unit-testing`)** | `firestore.rules` contra emulador local de Firestore (`firebase.json`). | **Sí (Node + emulador local si está activo)** | `node --test firestore.test.js` *(con `FIRESTORE_EMULATOR_HOST=127.0.0.1:8085` y emulador iniciado)* |
| **QA Manual (Cámara, Galería, Tema Oscuro)** | Captura física/virtual `TakePicture`, `PickVisualMedia`, UX real y contraste visual (`TC-01`..`TC-20` en `docs/TESTING_PLAN.md`). | **No (solo Streaming Emulator del usuario)** | Ejecución manual siguiendo `docs/TESTING_PLAN.md` |

---

## 3. Auditoría defensiva del código actual

> Criterios de evidencia: **Confirmado** (verificado en archivos inspeccionados), **Hipótesis** (comportamiento inferido dependiente de condiciones de ejecución) o **Requiere verificación externa** (depende de consola Firebase, Play Services o dispositivo real). No se incluyen valores de secretos.

### 3.1 Autorización por UID y validación en Firestore (`firestore.rules`)

- **Controles confirmados**:
  - Denegación por defecto global (`firestore.rules:4-6`).
  - Aislamiento estricto por dueño `isOwner(userId)` (`firestore.rules:24-26, 79-118`) exigiendo `request.auth != null && request.auth.uid == userId` y `data.userId == userId`.
  - Validación de lista blanca exacta de llaves (`hasAll`, `hasOnly`) en `create` (`84-95`) y protección de campos inmutables (`userId`, `source`, `createdAt`) más `affectedKeys().hasOnly(...)` en `update` (`101-115`), exigiendo `serverTimestamp()` (`<= request.time`).
- **Hallazgos**:
  - **DEF-01 [Confirmado | Severidad: Media]** — `firestore.rules:69`: `lineItemsSummary` solo valida tipo `string` para el índice `[0]` (`data.lineItemsSummary.size() == 0 || data.lineItemsSummary[0] is string`). *Impacto*: un cliente manipulado podría guardar tipos heterogéneos o cadenas muy extensas en los índices `[1..24]`. *Corrección mínima*: documentar la restricción de CEL en Firestore (que no permite iteración arbitraria) y reforzar el saneado estricto en lectura/escritura cliente, o añadir reglas para los primeros elementos si se acota la estructura. *Regresión*: test en `firestore.test.js` validando rechazo de `size() == 26` y elemento `[0]` no string.
  - **DEF-02 [Confirmado | Severidad: Baja]** — `firestore.rules:58-63`: `receiptDate` y `monthKey` validan patrón numérico (`^[0-9]{4}-[0-9]{2}-[0-9]{2}$` y `^[0-9]{4}-[0-9]{2}$`), pero no exigen que `monthKey == receiptDate[0:7]`. *Impacto*: un cliente directo podría desalinear la agrupación mensual respecto a la fecha del recibo. *Corrección mínima*: agregar `&& data.monthKey == data.receiptDate[0:7]` en `isValidExpense`. *Regresión*: caso en `firestore.test.js` con `receiptDate: "2026-11-28"` y `monthKey: "2026-01"` esperando `assertFails`.

### 3.2 Aislamiento de Room y cola entre usuarios y modo local

- **Controles confirmados**:
  - Todas las queries de `LocalExpenseDao` (`LocalExpenseDatabase.kt:79-103`) filtran por `userId = :userId`.
  - `AuthenticatedShell` y `ExpensesViewModel` usan `key = session.sessionKey` (`TicketFlowApp.kt:153, 177`), aislando instancias por usuario.
  - `ExpenseRepository.requireUserId` (`ExpenseRepository.kt:48-55`) aborta si `auth.currentUser?.uid != expectedUserId`.
- **Hallazgos**:
  - **DEF-03 [Confirmado | Severidad: Media]** — `TicketFlowApp.kt:133-159`: `isLocalTest` se inicializa desde `LocalTestSessionStore.isLocalTestActive(context)` (`SharedPreferences`). Si un usuario activó el modo prueba local en una sesión anterior y en un arranque posterior `FirebaseAuth` restaura un `currentUser != null`, `AppNavigation` muestra `GoogleCloud` sin limpiar `LocalTestSessionStore` (porque `onAuthSuccess` de `AuthScreen` no se ejecuta en restauraciones directas de `authStateFlow`). Al pulsar luego **Cerrar sesión**, `currentUser` pasa a `null` e `isLocalTest` sigue `true`, redirigiendo al usuario automáticamente al modo prueba local en vez de la pantalla de acceso. *Impacto*: transición inesperada de sesión tras logout de Google. *Corrección mínima*: limpiar `LocalTestSessionStore.setLocalTestActive(context, false)` mediante `LaunchedEffect(currentUser?.uid)` cuando `currentUser != null`. *Regresión*: prueba Robolectric en `AppNavigation` simulando `local_test_active = true` + `currentUser != null` seguido de `signOut`.
  - **DEF-04 [Confirmado | Severidad: Media]** — `ExpenseRepository.kt:96-97` y `LocalExpenseRepository.kt:30`: `ExpenseRepository.observePendingSyncCount(userId)` consulta `dao.observePendingSyncCount(userId)` sin validar `requireUserId(userId)`. Asimismo, los datos creados en `local_test_user` nunca se migran al iniciar sesión con Google, y los datos en Room de un usuario Google permanecen en `ticketflow_local.db` tras cerrar sesión. *Impacto*: bajo aislamiento por `userId` no hay fuga entre usuarios en la UI, pero la persistencia local permanece en disco sin cifrado ni purga opcional. *Corrección mínima*: verificar `auth.currentUser?.uid == userId` antes de observar conteos y documentar/decidir política de limpieza o migración local->nube. *Regresión*: test unitario verificando que `LocalExpenseDao` nunca mezcla filas entre `user_A`, `user_B` y `local_test_user`.
  - **DEF-05 [Confirmado | Severidad: Baja]** — `Receipt.kt:7-19` y `LocalExpenseDatabase.kt:107`: la entidad `Receipt` (tabla `receipts`) aún no tiene columna `userId` ni `Dao`. *Impacto*: ninguno hoy porque no se consulta en producción, pero sería un riesgo de fuga entre usuarios si se llegara a habilitar sin `userId`. *Corrección mínima*: agregar `userId` antes de crear cualquier `ReceiptDao` productivo o consolidar una sola tabla. *Regresión*: test de esquema Room verificando índices/columnas por usuario si se activa la tabla.

### 3.3 Reintentos, concurrencia y borrados (`ExpenseRepository.kt`)

- **Hallazgos**:
  - **DEF-06 [Confirmado | Severidad: Media]** — `ExpenseRepository.kt:128-132, 177-180, 204-210`: `addExpense`, `updateExpense` y `deleteExpense` (cuando `existing != null`) realizan `dao.upsertExpense(...)` y luego llaman `syncSingleEntity`, pero **ignoran el `Result` fallido** de `syncSingleEntity` y devuelven `Result.success(...)`. Como resultado, `ExpensesViewModel.saveExpense` / `deleteExpense` (`ExpensesViewModel.kt:297-332`) siempre notifica éxito (`"Gasto guardado"` / `"Gasto eliminado"`) aunque la subida a Firestore haya fallado por red o permisos. Además, `deleteExpense` tiene comportamiento asimétrico si `existing == null` (`207-208`), donde sí falla. *Impacto*: el usuario puede asumir que ya subió a la nube o que un borrado se propagó cuando en realidad quedó `PENDING_*` (aunque el badge/banner de pendiente sí lo refleja). *Corrección mínima*: exponer en el resultado o estado si quedó sincronizado o pendiente en Room, y registrar fallo explícito si es `PERMISSION_DENIED` (no recuperable por reintento). *Regresión*: test de `ExpenseRepository` con Firestore fallando por `UNAVAILABLE` vs `PERMISSION_DENIED`.
  - **DEF-07 [Confirmado | Severidad: Media]** — `ExpenseRepository.kt:128-131, 177-180, 298-384`: `dao.upsertExpense(stagedUpdate)` en `updateExpense` ocurre **fuera** de `syncMutex`, mientras `syncSingleEntity` toma `syncMutex` para subir la entidad pasada por parámetro y luego escribe `entity.copy(syncStatus = SYNCED)` (`356-361`). *Impacto* (**Hipótesis de carrera bajo concurrencia**): si `syncPending()` está enviando `v1` bajo `syncMutex` y el usuario edita rápidamente a `v2`, `syncSingleEntity(v1)` podría sobrescribir el estado a `SYNCED` después de que `v2` guardó `PENDING_UPDATE`, dejando `v2` sin subir. *Corrección mínima*: envolver la escritura local inicial en `syncMutex` o validar que `dao.getExpenseById(id, uid)?.updatedAtMillis == entity.updatedAtMillis` antes de marcar `SYNCED`. *Regresión*: test de concurrencia con `CompletableDeferred` simulando edición durante una subida en curso.
  - **DEF-08 [Confirmado | Severidad: Baja]** — `ExpenseRepository.kt:355`: si un documento fue eliminado remotamente en Firestore mientras localmente quedó en `PENDING_UPDATE`, `docRef.update(updates)` fallará indefinidamente con `NOT_FOUND` en cada `syncPending()`. *Impacto*: banner de pendiente atascado para ese ítem. *Corrección mínima*: manejar `FirebaseFirestoreException.Code.NOT_FOUND` en `PENDING_UPDATE` (recrear con `set` o limpiar según política) y en `PENDING_DELETE` (tratar `NOT_FOUND` como eliminado exitoso). *Regresión*: test de `syncPending` ante `NOT_FOUND`.

### 3.4 Firebase App Check debug/release (`AppCheckHelper.kt`, `MainActivity.kt`)

- **Controles confirmados**:
  - `configureAppCheck(this, intent)` se ejecuta antes de `setContent` en `MainActivity.kt:15`.
  - Rama `BuildConfig.DEBUG` vs release separada (`AppCheckHelper.kt:25-66`), con `recaptcha_site_key` declarada en recursos XML generados.
- **Hallazgos**:
  - **DEF-09 [Confirmado en código | Severidad: Baja / Media en builds debug]** — `AppCheckHelper.kt:26-37` y `AndroidManifest.xml:22-32`: `MainActivity` es `exported="true"` (launcher) y en `BuildConfig.DEBUG` lee `FIREBASE_APPCHECK_DEBUG_TOKEN` desde `intent.getStringExtra(...)` escribiéndolo en `SharedPreferences`. *Impacto*: en builds release está deshabilitado (`if (BuildConfig.DEBUG)`), pero en builds debug cualquier otro proceso podría inyectar el extra. *Corrección mínima*: asegurar que `isDebuggable` nunca se publique y restringir el consumo del extra solo cuando no haya secreto ya persistido o únicamente en entornos de prueba. *Regresión*: test Robolectric verificando que en ruta no-debug nunca lee `DEBUG_TOKEN_EXTRA`.
  - **DEF-10 [Requiere verificación externa | Severidad: Media]** — Verificar en Firebase Console que: (1) el token debug esté registrado si se usa App Check enforced en desarrollo, (2) `RecaptchaAppCheckProviderFactory` tenga el `recaptcha_site_key` activo en Play/reCAPTCHA Enterprise y (3) `app/build.gradle.kts:46` (`isMinifyEnabled = false` en `release`) sea evaluado antes de distribución en Play Store.

### 3.5 Manejo de secretos y datos de recibos en logs

- **Controles confirmados**:
  - `.env.example` limpio; no hay `GEMINI_API_KEY` ni credenciales hardcodeadas en `app/src/main/java`.
  - Ningún `Log.*` imprime contenido de recibos (`merchantName`, montos, conceptos, notas) ni el valor de tokens de App Check.
- **Hallazgos**:
  - **DEF-11 [Confirmado | Severidad: Media]** — `FirestoreErrorHandler.kt:30-55`: construye y escribe en `Log.e("FirestoreError", ...)` un JSON con `userId`, `email`, `providerInfo` (incluyendo emails) y `path` en todas las variantes, incluyendo `release`. *Impacto*: exposición de PII (`email`, `uid`) en logs del sistema en producción. *Corrección mínima*: emitir `authInfo` detallado únicamente cuando `BuildConfig.DEBUG` sea `true` y omitir/enmascarar `email` en release. *Regresión*: test unitario sobre `handleFirestoreError` (o formateador interno) asegurando que en modo release no expone `email`.
  - **DEF-12 [Confirmado | Severidad: Baja]** — `AndroidManifest.xml:13-15`, `backup_rules.xml`, `data_extraction_rules.xml`: `android:allowBackup="true"` con reglas de exclusión vacías/comentadas. *Impacto*: `ticketflow_local.db` y `ticketflow_local_session` podrían incluirse en respaldos en la nube del dispositivo. *Corrección mínima*: excluir `ticketflow_local_session.xml` (estado de sesión) y definir explícitamente si `ticketflow_local.db` debe respaldarse o excluirse. *Regresión*: revisión de `backup_rules.xml` y `data_extraction_rules.xml` en lint/build.

### 3.6 Límites de tamaño y decodificación de imágenes (`ReceiptAiRepository.kt`)

- **Controles confirmados**:
  - Reescalado a `maxSide = 1600` (`ReceiptAiRepository.kt:197-229`) en `Dispatchers.IO` y timeout de `60_000L` ms (`115`).
- **Hallazgos**:
  - **DEF-13 [Confirmado | Severidad: Media]** — `ReceiptAiRepository.kt:134, 197-229`: `catch (e: Exception)` no captura `OutOfMemoryError` (`Error`), y en API < 28 `inSampleSize` solo reduce en potencias de 2 sin reciclar el `Bitmap` tras la llamada ni limitar tamaño/resolución extrema antes de subir al SDK. Además, en API 28+ (`202`) `ALLOCATOR_SOFTWARE` coloca el bitmap en memoria de software. *Impacto*: fotos panorámicas o corruptas en dispositivos de poca RAM podrían provocar crash `OOM` en lugar de `Result.failure`. *Corrección mínima*: validar dimensiones (`boundsOpts` > 0 y tope razonable), reciclar el `Bitmap` en `finally` tras `generateContent` y capturar `OutOfMemoryError` devolviendo `Result.failure`. *Regresión*: test Robolectric con imagen simulada de dimensiones extremas o stream corrupto retornando `Result.failure`.
  - **DEF-14 [Confirmado | Severidad: Baja]** — `ScanAndReviewSheet.kt:791-799`: `createTempReceiptUri` escribe archivos `receipt_<timestamp>.jpg` en `cacheDir/captures/` sin limpiarlos cuando se cancela o finaliza el análisis. *Impacto*: acumulación progresiva de caché local. *Corrección mínima*: limpiar capturas antiguas (>24h o tras finalizar escaneo) en `cacheDir/captures/`. *Regresión*: test verificando limpieza del directorio temporal.

### 3.7 URI / FileProvider y permisos de compartición

- **Controles confirmados**:
  - `FileProvider` no exportado (`AndroidManifest.xml:34-42`), `PickVisualMedia` sin permisos amplios de almacenamiento (`ScanAndReviewSheet.kt:130-136`), y `FLAG_GRANT_READ_URI_PERMISSION` en el `Intent` de compartir CSV (`TicketFlowApp.kt:365`).
- **Hallazgos**:
  - **DEF-15 [Confirmado | Severidad: Media]** — `ScanAndReviewSheet.kt:105`: `pendingCameraUri` usa `remember { mutableStateOf<Uri?>(null) }` en vez de `rememberSaveable`. *Impacto*: si Android mata/recrea la Activity mientras la app de cámara externa está abierta (rotación o baja memoria), al volver `pendingCameraUri` es `null` y la foto tomada se pierde silenciosamente. *Corrección mínima*: usar `rememberSaveable` (guardando el `String` de la `Uri`). *Regresión*: test Robolectric de recreación de estado/Activity verificando preservación de `pendingCameraUri`.
  - **DEF-16 [Confirmado | Severidad: Baja]** — `file_paths.xml:3-5`: expone todo `cacheDir` (`path="."`) en lugar de restringirse a `captures/` y `exports/`. *Corrección mínima*: declarar solo `<cache-path name="captures" path="captures/" />` y `<cache-path name="exports" path="exports/" />`. *Regresión*: test Robolectric de `FileProvider.getUriForFile` sobre `captures/` y `exports/` tras restringir rutas.

### 3.8 Salida de IA tratada como datos no confiables (`ReceiptAiRepository.kt`)

- **Controles confirmados**:
  - Uso de `Schema.obj` estricto y saneado posterior en `parseReceiptJson` (`140-195`) + segunda barrera en `ExpenseDataSupport.validateAndNormalize`.
- **Hallazgos**:
  - **DEF-17 [Confirmado | Severidad: Media]** — `ReceiptAiRepository.kt:141, 145, 156-160, 178` y `ExpenseStore.kt:69`:
    1. `JSONObject(jsonString)` no está aislado para errores de parseo en `parseReceiptJson` (si el modelo devolviera texto no-JSON o truncado, propaga `JSONException` cruda).
    2. Valores `Double` extremos (`> 10_000_000.0`, `NaN` o `Infinity` de JSON malformado) no se acotan en `parseReceiptJson`, pudiendo pasar al formulario y fallar solo al guardar.
    3. `Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")` permite fechas calendario inválidas como `2026-02-31` o `2026-13-45` tanto en `parseReceiptJson` como en `ExpenseDataSupport.validateAndNormalize` y `ReceiptReviewForm`.
    4. `confidenceNote` (`178`) carece de límite `.take(300)`.
  - *Corrección mínima*: validar fecha calendario real (`SimpleDateFormat` con `isLenient = false` o `java.time.LocalDate`), acotar importes finitos `[0.0, 10_000_000.0]`, limitar `confidenceNote` a 300 chars y traducir `JSONException` a mensaje claro en español. *Regresión*: tests unitarios en `ReceiptJsonParserTest` y `ExpenseDataSupportTest`.

### 3.9 CSV seguro para hojas de cálculo (`ExpenseStore.kt`)

- **Hallazgos**:
  - **DEF-18 [Confirmado | Severidad: Alta]** — `ExpenseStore.kt:144-151`: `ExpenseDataSupport.escapeCsv` elimina `\r`/`\n` y entrecomilla comas y comillas dobles, **pero no neutraliza inyección de fórmulas CSV/Excel/Sheets** (`=`, `+`, `-`, `@`, `\t` al inicio del campo). Un comercio, nota o concepto extraído por IA o ingresado manualmente (ej. `=HYPERLINK("https://...", "Ver")` o `+CMD|...`) se exporta sin protección y puede ejecutarse al abrir el CSV en una hoja de cálculo. *Corrección mínima*: si `cleaned.trimStart()` comienza con `=`, `+`, `-`, `@` o `\t`, prefijar `'` antes de aplicar el entrecomillado RFC-4180. *Regresión*: test en `ExpenseDataSupportTest` verificando que `=1+1`, `  +SUM(A1)`, `-10+2` y `@cmd` quedan prefijados con `'` en el CSV resultante.

---

## 4. Primer lote de implementación sugerido (Fase 2)

Ordenado para ser pequeño, incremental y 100% verificable con `gradle :app:testDebugUnitTest` (y emulador Firestore opcional):

1. **Paso 1 — Corrección mínima de testabilidad y defectos de seguridad P0/P1** *(solo tras aprobar Fase 2)*:
   - Endurecer `ExpenseDataSupport.escapeCsv` contra inyección de fórmulas (`DEF-18`) y validación de calendario estricto (`DEF-17`).
   - Hacer `internal` / extraer `parseReceiptJson` en `ReceiptAiRepository` con cotas finitas y límite de `confidenceNote` (`DEF-17`).
   - Corregir `ExampleRobolectricTest.kt` (`"My Application"` -> `"TicketFlow"`).
2. **Paso 2 — Tests unitarios JVM puros (máxima velocidad y determinismo)**:
   - `app/src/test/java/com/example/data/repository/ExpenseDataSupportTest.kt`: cubre `UT-01`, `UT-03`, `UT-04`, `UT-05` y regresión CSV (`UT-12` lógica pura).
   - `app/src/test/java/com/example/data/repository/ReceiptJsonParserTest.kt`: cubre `UT-06` y casos malformados de `DEF-17`.
   - `app/src/test/java/com/example/ui/components/FormattingUtilsAndModelTest.kt`: cubre `UT-13`.
3. **Paso 3 — Tests de `ExpensesViewModel` con fakes y coroutines de prueba**:
   - `app/src/test/java/com/example/testutil/FakeExpenseStore.kt` + `MainDispatcherRule.kt`.
   - `app/src/test/java/com/example/ui/viewmodel/ExpensesViewModelTest.kt`: cubre `UT-07`, `UT-08` y aislamiento de sesiones `UT-09` (capa ViewModel).
4. **Paso 4 — Tests Robolectric de Room, migraciones y validación de formulario `12,50` / comercio vacío**:
   - `app/src/test/java/com/example/data/local/LocalExpenseDaoAndMigrationTest.kt`: cubre `UT-11` (`MIGRATION_1_2`, `MIGRATION_2_3`, aislamiento por `userId`, `PENDING_*`).
   - `app/src/test/java/com/example/ui/screens/ScanReviewFormRobolectricTest.kt`: cubre `UT-02` (`12,50` -> `12.50` y rechazo de comercio vacío en UI).

### Criterios de aceptación del primer lote

- `gradle :app:testDebugUnitTest` pasa al 100% sin fallos ni tests deshabilitados.
- Todos los casos `UT-01` a `UT-13` (excepto pruebas de emulador Firestore `UT-14`, que permanecen en `firestore.test.js`) están implementados y verdes en JVM/Robolectric.
- Ningún test depende de red real, credenciales de usuario ni Firebase en producción.
- Los defectos críticos de datos/seguridad (`DEF-18` CSV, `DEF-17` parser/fechas) cuentan con prueba de regresión explícita.
