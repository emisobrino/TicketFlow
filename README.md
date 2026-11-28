# TicketFlow

**Escáner inteligente de recibos y control de gastos online con IA multimodal para Android.**

TicketFlow permite fotografiar tickets y comprobantes de compra, extraer automáticamente el comercio, fecha, subtotal, IVA/impuestos, categoría y conceptos mediante IA, guardarlos de forma segura primero en **Room** y sincronizarlos en la nube con **Cloud Firestore**.

---

## Capturas de uso

| Resumen | Gastos y filtros | Reportes y balance fiscal |
| :---: | :---: | :---: |
| <img src="docs/screenshots/resumen.png" alt="Panel Resumen de TicketFlow en modo oscuro" width="260" /> | <img src="docs/screenshots/gastos.png" alt="Listado y filtros de Gastos en TicketFlow en modo oscuro" width="260" /> | <img src="docs/screenshots/reportes.png" alt="Reportes y balance fiscal de TicketFlow en modo oscuro" width="260" /> |
| **Resumen (`Resumen`)**: Totales por moneda, IVA/impuestos, deducibles, modo de prueba local y acceso directo al escáner. | **Gastos (`Gastos`)**: Búsqueda por comercio, proyecto o categoría, filtros rápidos (*Solo deducibles* y categorías) y detalle de cada comprobante. | **Reportes (`Reportes`)**: Balance fiscal, proporción deducible, desglose por categoría y exportación contable en CSV o PDF. |

---

## Funcionalidades principales

- **Captura flexible de comprobantes**:
  - **Cámara**: Toma una foto directa del ticket desde la app (solicitud de permiso `CAMERA` en tiempo de ejecución).
  - **Galería**: Selección mediante Android Photo Picker (`PickVisualMedia`) sin permisos invasivos de almacenamiento.
  - **Carga manual rápida**: Registro directo de comercio, fecha, moneda, importe, IVA, proyecto/cliente y notas.
- **Extracción automática con IA multimodal**:
  - Analiza la imagen del recibo mediante **Firebase AI Logic** (`gemini-3.8-flash`) devolviendo JSON estructurado con comercio, fecha (`yyyy-MM-dd`), moneda, subtotal, impuestos, total, lista de conceptos y sugerencia de categoría y deducibilidad.
- **Persistencia local con Room + Sincronización con Firestore**:
  - Cada alta, edición o baja se guarda primero en la base de datos local **Room** (`TicketFlowDatabase`) con estados de sincronización (`SYNCED`, `PENDING_CREATE`, `PENDING_UPDATE`, `PENDING_DELETE`), evitando pérdida de información sin conexión.
  - Cuando inicias sesión con Google, la app sincroniza automáticamente con **Cloud Firestore** (`/users/{userId}/expenses/{expenseId}`) y muestra un indicador **Pendiente** en cada registro o un banner superior con el botón **Sincronizar** si hay cambios locales por subir.
- **Dos modos de acceso**:
  - **Continuar con Google** (Credential Manager + Firebase Auth) para respaldo en la nube y acceso multi-dispositivo.
  - **Modo prueba local** para evaluar la aplicación al instante sin vincular una cuenta de Google, guardando los recibos únicamente en este dispositivo.
- **Búsqueda, filtros y diseño adaptativo**:
  - Búsqueda por comercio, proyecto o categoría, filtro por mes, filtro de *Solo deducibles* y diseño adaptativo (`NavigationBar` en teléfonos y `NavigationRail` + panel maestro-detalle en pantallas anchas `>= 600dp`).
- **Reportes contables en CSV**:
  - Genera archivos `.csv` listos para Excel o Google Sheets a partir de los filtros activos y los comparte mediante `FileProvider`.

---

## Guía rápida de uso

1. **Inicia sesión**
   - Elige **Continuar con Google** para sincronizar tus gastos en Firestore, o pulsa **Entrar en modo prueba local** para probar la app sin cuenta.
2. **Escanea o registra un gasto**
   - Pulsa el botón flotante **Escanear** (`+ Escanear`).
   - Selecciona **Tomar foto del recibo**, **Elegir imagen de galería** o **Carga manual rápida**.
3. **Revisa y confirma los datos**
   - Si usaste cámara o galería, la IA completará comercio, fecha, total, IVA, categoría (`Materiales`, `Combustible`, `Herramientas`, `Comida`, `Transporte`, `Servicios`, `Otros`) y conceptos.
   - Ajusta cualquier campo si lo necesitas, marca si es **Deducible fiscal** y pulsa **Guardar gasto**.
4. **Controla la sincronización**
   - Los cambios se almacenan de inmediato en Room. Si no hay conexión en ese momento, verás la etiqueta **Pendiente** en el recibo y un aviso superior con el botón **Sincronizar** para reintentar cuando quieras.
5. **Consulta y exporta**
   - En **Resumen** puedes filtrar por mes o tocar una categoría para filtrar movimientos.
   - En **Gastos** puedes buscar por texto, filtrar deducibles y abrir el detalle de cualquier ticket para editarlo o eliminarlo.
   - En **Reportes** revisa tu balance fiscal y pulsa **Exportar CSV** para compartir tu reporte contable.

---

## Stack tecnológico y arquitectura

- **Lenguaje y UI**: Kotlin, Jetpack Compose, Material Design 3, Navigation / Estado reactivo MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`).
- **Base de datos local**: Room (`LocalExpenseEntity`, `Receipt`, `LocalExpenseDao`, migraciones versionadas) con KSP.
- **Nube, Autenticación e IA**:
  - Firebase Authentication + Jetpack Credential Manager (`GetSignInWithGoogleOption`).
  - Cloud Firestore (reglas por usuario `request.auth.uid == userId`).
  - Firebase AI Logic (`Firebase.ai`) + Firebase App Check.
- **Cámara e Imágenes**: CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`), `ActivityResultContracts.TakePicture`, `PickVisualMedia` y Coil.

### Estructura principal del proyecto

```text
app/src/main/java/com/example/
├── core/                  # AuthManager (Google + modo local), AppCheckHelper, manejo de errores Firestore
├── data/
│   ├── local/             # TicketFlowDatabase (Room), LocalExpenseEntity, LocalExpenseDao, Receipt, LocalExpenseRepository
│   ├── model/             # Expense, ExpenseCategory, SyncStatus, ExpenseDraftInput, ExpenseSummary
│   └── repository/        # ExpenseStore, ExpenseRepository (staging Room -> Firestore), ReceiptAiRepository
└── ui/
    ├── components/        # Tarjetas resumen, barras por categoría, ítems con estado de sincronización y detalle
    ├── screens/           # AuthScreen, DashboardScreen, ExpensesScreen, ReportsScreen, ScanAndReviewSheet
    ├── theme/             # Paleta Esmeralda/Ámbar, tipografía (Space Grotesk & Plus Jakarta Sans) y Theme.kt
    └── viewmodel/         # ExpensesViewModel
```

---

## Configuración y compilación local

1. **Requisitos previos**:
   - Android Studio (Koala / Ladybug o superior) con JDK 11+ y Android SDK 36 (`minSdk 24`).
   - Un proyecto de **Firebase** con **Authentication (Google Sign-In)**, **Cloud Firestore**, **App Check** y **Firebase AI Logic** habilitados.
2. **Configuración de Firebase**:
   - Coloca tu archivo `google-services.json` dentro de `app/`.
   - Verifica que `app/src/main/res/values/firebase_applet_config.xml` contenga tu `firestore_database_id` y `default_web_client_id`.
   - Despliega las reglas de seguridad definidas en `firestore.rules`.
3. **Compilar la aplicación**:
   ```bash
   gradle assembleDebug
   ```
   *(O abre el proyecto directamente en Android Studio y ejecuta en un dispositivo físico o emulador).*
