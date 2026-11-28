# Plan de Testing Manual y Checklist de QA — TicketFlow

Guía paso a paso para ejecutar pruebas manuales (QA) sobre **TicketFlow** en emulador Android o dispositivo físico, priorizando el **escaneo de recibos con IA multimodal** y la **carga manual**, además de la verificación de persistencia temporal en **Room**, sincronización con **Cloud Firestore**, modo oscuro y exportación CSV.

---

## 1. Preparación del entorno de pruebas

Antes de iniciar la ejecución de los casos, verifica los siguientes requisitos:

- **Dispositivo / Emulador**: Android API 24+ (recomendado API 34–36) con cámara virtual configurada en el emulador.
- **Imágenes de prueba en galería**: Carga al menos 3 imágenes en el dispositivo/emulador:
  1. Un ticket o factura legible con comercio, fecha, conceptos, IVA y total.
  2. Un ticket borroso, cortado o con baja iluminación.
  3. Una imagen que **no** sea un recibo (ej. paisaje o captura aleatoria) para probar casos borde de IA.
- **Conectividad**: Capacidad de alternar **Modo Avión / Sin Wi-Fi** y **Con conexión** para validar almacenamiento en Room y sincronización diferida.
- **Cuentas de acceso**:
  - Una cuenta de Google configurada en el dispositivo/emulador (para pruebas con Firestore).
  - Modo **Prueba local** disponible sin cuenta de Google.
- **Apariencia**: Probar los flujos principales tanto en **Tema Claro** como en **Tema Oscuro** del sistema.

---

## 2. Prioridad P0 — Escaneo con IA Multimodal (Cámara y Galería)

| ID | Caso de prueba | Precondiciones | Pasos paso a paso | Resultado esperado | Estado |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **TC-01** | Apertura del selector de origen desde FAB | Sesión iniciada (Google o Prueba local). | 1. En cualquiera de las pestañas (`Resumen`, `Gastos`, `Reportes`), pulsar el botón flotante **Escanear**. | Se abre el modal inferior **Registrar nuevo gasto** con 3 tarjetas: *Tomar foto del recibo*, *Elegir imagen de galería* y *Carga manual rápida*. | [ ] |
| **TC-02** | Permiso de cámara denegado | Permiso `CAMERA` aún no concedido (o revocado en Ajustes). | 1. Pulsar **Escanear**.<br>2. Seleccionar **Tomar foto del recibo**.<br>3. En el diálogo del sistema, pulsar **No permitir / Denegar**. | La app no se cierra ni bloquea. Muestra un aviso en color error indicando que se necesita permiso de cámara y sugiere elegir una imagen de la galería. | [ ] |
| **TC-03** | Escaneo exitoso desde cámara con IA | Permiso `CAMERA` concedido o aceptado en el paso. | 1. Pulsar **Escanear** > **Tomar foto del recibo**.<br>2. Capturar la foto de un recibo legible y confirmar en la cámara.<br>3. Esperar a que termine la animación. | 1. Aparece la vista previa con el haz animado y texto *Analizando recibo con IA...*.<br>2. Tras el análisis, abre **Verificar recibo** con la miniatura arriba, nota de confianza de IA y campos prellenados (*Comercio*, *Total*, *IVA*, *Moneda*, *Fecha*, *Categoría*, *Deducible* y *Conceptos*). | [ ] |
| **TC-04** | Escaneo exitoso desde galería (Photo Picker) | Imagen de ticket legible en la galería del dispositivo. | 1. Pulsar **Escanear** > **Elegir imagen de galería**.<br>2. Seleccionar la foto del ticket desde el selector de Android.<br>3. Esperar la respuesta de la IA. | El selector abre sin solicitar permisos amplios de almacenamiento. La IA extrae los importes, fecha (`AAAA-MM-DD`), categoría y conceptos en **Verificar recibo**. | [ ] |
| **TC-05** | Edición de datos extraídos por IA antes de guardar | Estar en **Verificar recibo** tras `TC-03` o `TC-04`. | 1. Modificar el *Comercio* y ajustar el *Total* o *IVA*.<br>2. Cambiar la *Categoría* tocando otro chip (ej. `Herramientas`).<br>3. Agregar un concepto nuevo en *Conceptos* pulsando `+` y eliminar uno con `X`.<br>4. Activar/desactivar *Gasto deducible de impuestos* y añadir *Proyecto / Cliente*.<br>5. Pulsar **Guardar gasto**. | El modal se cierra, aparece el Snackbar *"Gasto guardado"* y el recibo se muestra en **Resumen** y **Gastos** con los valores corregidos por el usuario (no los originales sin editar) y el ícono de escaneo IA. | [ ] |
| **TC-06** | Extracción con recibo borroso o imagen no válida | Imagen borrosa o foto que no es un ticket. | 1. Pulsar **Escanear** > **Elegir imagen de galería**.<br>2. Seleccionar una foto borrosa o ajena a un recibo. | Si la IA detecta baja legibilidad, muestra una advertencia en la nota de confianza o fecha por defecto de hoy; si falla la extracción, pasa a la pantalla *No se pudo completar el análisis* con opciones **Carga manual** y **Reintentar**. | [ ] |

---

## 3. Prioridad P0 — Carga Manual Rápida y Validaciones de Formulario

| ID | Caso de prueba | Precondiciones | Pasos paso a paso | Resultado esperado | Estado |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **TC-07** | Alta exitosa mediante carga manual | Sesión iniciada. | 1. Pulsar **Escanear** > **Carga manual rápida**.<br>2. Ingresar `Comercio o proveedor *`: *"Ferretería Norte"*.<br>3. Ingresar `Total *`: `125.50`, `IVA / Imp.`: `20.08`, `Moneda`: `mxn`.<br>4. Verificar `Fecha` con formato `AAAA-MM-DD`.<br>5. Seleccionar categoría `Materiales`, agregar 2 conceptos y notas.<br>6. Pulsar **Guardar gasto**. | La moneda se normaliza a mayúsculas (`MXN`), el modal se cierra, muestra *"Gasto guardado"* y el gasto aparece en la lista con el monto formateado y etiqueta *Deducible* si quedó activa. | [ ] |
| **TC-08** | Validación de comercio obligatorio | Estar en **Carga manual rápida**. | 1. Dejar vacío *Comercio o proveedor \**.<br>2. Llenar un total válido (`50.00`).<br>3. Pulsar **Guardar gasto**. | No guarda ni cierra el modal. Muestra el error en rojo: *"Ingresa el nombre del comercio."* | [ ] |
| **TC-09** | Validación de importes inválidos o negativos | Estar en **Carga manual rápida**. | 1. Escribir comercio válido.<br>2. Ingresar `-10` o texto no numérico en *Total \** y pulsar **Guardar gasto**.<br>3. Corregir *Total* a `100` e ingresar `-5` en *IVA / Imp.*.<br>4. Pulsar **Guardar gasto**. | Primero muestra *"Ingresa un importe total válido."* y luego *"El impuesto no puede ser negativo."* hasta corregir ambos valores. | [ ] |
| **TC-10** | Soporte de separador decimal con coma y punto | Estar en **Carga manual rápida**. | 1. Ingresar `49,95` (con coma) en *Total \** y `7,99` en *IVA / Imp.*.<br>2. Completar comercio y fecha válida.<br>3. Pulsar **Guardar gasto**. | Se convierte correctamente a `49.95` y `7.99` sin error de formato ni pérdida de decimales. | [ ] |
| **TC-11** | Validación de formato de fecha (`AAAA-MM-DD`) | Estar en **Carga manual rápida**. | 1. Completar comercio y total.<br>2. Cambiar *Fecha* a `28/11/2026` o `2026-11`.<br>3. Pulsar **Guardar gasto**. | Bloquea el guardado y muestra: *"La fecha debe seguir el formato AAAA-MM-DD."* | [ ] |
| **TC-12** | Límites de longitud y tope de conceptos (`25`) | Estar en **Verificar recibo** o **Carga manual rápida**. | 1. Intentar pegar más de 120 caracteres en *Comercio* y más de 500 en *Notas*.<br>2. Agregar conceptos hasta llegar a `25/25`. | *Comercio* se limita a 120 caracteres, *Notas* a 500 y al llegar a 25 conceptos desaparece el campo para agregar más (mostrando `Conceptos (25/25)`). | [ ] |

---

## 4. Prioridad P1 — Manejo de Errores de Red, Room y Sincronización Firestore

| ID | Caso de prueba | Precondiciones | Pasos paso a paso | Resultado esperado | Estado |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **TC-13** | Fallo de análisis IA sin conexión y recuperación | Dispositivo en **Modo Avión** (sin internet). | 1. Pulsar **Escanear** > **Elegir imagen de galería** y elegir un ticket.<br>2. Esperar error de red.<br>3. Probar botón **Carga manual** o restaurar internet y pulsar **Reintentar**. | Muestra la pantalla *No se pudo completar el análisis*. **Carga manual** abre el formulario limpio; **Reintentar** con conexión relanza el análisis sobre la misma imagen sin volver a seleccionarla. | [ ] |
| **TC-14** | Staging temporal en Room sin conexión (Cuenta Google) | Sesión iniciada con **Google**. Activar **Modo Avión**. | 1. Crear un gasto manual (`TC-07`) estando sin conexión.<br>2. Observar la tarjeta del gasto y la parte superior de la app.<br>3. Cerrar la app por completo y volver a abrirla aún sin conexión. | 1. El gasto se guarda inmediatamente en Room.<br>2. En la lista muestra el ícono y etiqueta **Pendiente**.<br>3. Arriba aparece el banner *"1 recibo pendiente en Room"* con el botón **Sincronizar**.<br>4. Al reabrir la app, el gasto sigue visible desde Room. | [ ] |
| **TC-15** | Sincronización manual y automática al recuperar red | Haber ejecutado `TC-14` con al menos 1 recibo pendiente en Room. | 1. Desactivar **Modo Avión** (recuperar internet).<br>2. Pulsar **Sincronizar** en el banner superior (o reiniciar la app para probar sync automática).<br>3. Abrir el detalle del recibo sincronizado. | El indicador del banner cambia a *Sincronizando...*, aparece el Snackbar de confirmación (*"1 gasto sincronizado con Firestore"*), desaparecen el banner y la etiqueta **Pendiente**, y en el detalle figura `Sincronización: Sincronizado`. | [ ] |
| **TC-16** | Aislamiento en Modo Prueba Local | Cerrar sesión y entrar con **Entrar en modo prueba local**. | 1. Verificar badge **Prueba local** en la barra superior.<br>2. Registrar 1 gasto manual y 1 escaneo IA (con red).<br>3. Cerrar y reabrir la app. | Los gastos persisten localmente en Room tras reiniciar la app y **no** muestran banner ni intento de subida a Firestore. | [ ] |

---

## 5. Prioridad P2 — Edición, Eliminación, Filtros, Tema Oscuro y Exportación CSV

| ID | Caso de prueba | Precondiciones | Pasos paso a paso | Resultado esperado | Estado |
| :--- | :--- | :--- | :--- | :--- | :---: |
| **TC-17** | Edición y eliminación de recibo existente | Al menos 2 gastos registrados. | 1. Tocar un gasto en **Resumen** o **Gastos**.<br>2. En el detalle, pulsar **Editar**, cambiar el importe y pulsar **Actualizar gasto**.<br>3. Abrir otro gasto, pulsar **Eliminar** y confirmar en el diálogo. | La edición actualiza el importe y los totales del resumen inmediatamente. La eliminación pide confirmación y retira el recibo de la lista y de Room/Firestore. | [ ] |
| **TC-18** | Búsqueda, filtros combinados y resumen interactivo | Varios gastos de distintas categorías, meses y deducibilidad. | 1. En **Resumen**, tocar una categoría dentro de *Gasto por categoría* y cambiar el chip de mes.<br>2. Ir a **Gastos**, escribir en *Buscar comercio, proyecto o categoría* y activar el chip *Solo deducibles*.<br>3. Si no hay resultados, pulsar **Limpiar filtros**. | Los totales, el desglose y la lista se actualizan en tiempo real según los filtros activos; **Limpiar filtros** restaura todos los movimientos. | [ ] |
| **TC-19** | Reporte contable y exportación a CSV | Al menos 1 gasto en el filtro actual. | 1. Ir a la pestaña **Reportes**.<br>2. Verificar *Balance fiscal* (Total, IVA, Deducible, No deducible y % barra).<br>3. Pulsar **Exportar CSV (N)**. | Se genera el archivo `.csv` y se abre el selector nativo de Android para compartirlo o guardarlo sin errores de permisos ni `FileProvider`. | [ ] |
| **TC-20** | Verificación visual en Modo Oscuro y rotación/tablet | Activar **Tema Oscuro** en Ajustes de Android. | 1. Recorrer **Login**, **Resumen**, **Gastos**, **Reportes** y el modal **Escanear / Verificar recibo**.<br>2. Probar en ventana ancha (`>= 600dp` o tablet en horizontal). | Todos los textos, tarjetas, campos de texto, chips e indicadores mantienen buen contraste en modo oscuro; en pantalla ancha aparece el `NavigationRail` lateral y la vista maestro-detalle en **Gastos**. | [ ] |

---

## 6. Checklist final de liberación (QA Sign-Off)

- [ ] **Escaneo IA (Cámara)**: Permiso solicitado correctamente, captura estable y extracción JSON precisa.
- [ ] **Escaneo IA (Galería)**: Photo Picker funcional sin solicitar permisos de almacenamiento amplio.
- [ ] **Carga Manual**: Alta rápida funcional con validaciones claras para comercio, importes y fecha.
- [ ] **Resiliencia Offline (Room)**: Altas, ediciones y bajas persisten localmente y muestran estado `Pendiente` hasta sincronizar.
- [ ] **Sincronización Cloud (Firestore)**: Subida automática/manual exitosa con cuenta de Google sin duplicados.
- [ ] **Reportes y UX**: Exportación CSV operativa, filtros consistentes y legibilidad verificada en modo claro y modo oscuro.
