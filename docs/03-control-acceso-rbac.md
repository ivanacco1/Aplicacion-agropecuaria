# 👥 Control de Acceso Basado en Roles (RBAC)

## 1. Definición de Roles del Negocio Ganadero

Para garantizar una estricta segregación de funciones (*Separation of Duties*) exigida por auditorías contables y sanitarias agropecuarias, **AgroStock Ganadero** define **4 roles con límites operativos inquebrantables**:

```mermaid
graph TD
    classDef owner fill:#dbeafe,stroke:#1d4ed8,stroke-width:2px;
    classDef vet fill:#dcfce7,stroke:#15803d,stroke-width:2px;
    classDef foreman fill:#fef3c7,stroke:#b45309,stroke-width:2px;
    classDef viewer fill:#f3e8ff,stroke:#6b21a8,stroke-width:2px;

    R1["👑 OWNER (Dueño / Administrador)<br/>• Valuación Patrimonial & Márgenes<br/>• Pizarra Precios Mercado<br/>• Facturación & Altas de Usuarios<br/>• Copias de Seguridad"]:::owner

    R2["🩺 VET (Veterinario / Sanitarista)<br/>• Catálogo de Fármacos & Costos<br/>• Registro de Vacunaciones & Dosis<br/>• Semáforo de Carencia SENASA<br/>• Emisión de Guías de Despacho DTe"]:::vet

    R3["🤠 FOREMAN (Capataz / Operador de Campo)<br/>• Modo Manga Táctil<br/>• Pesajes de Animales Individuales<br/>• Nacimientos & Mortandades<br/>• Rotación y Movimiento de Potreros"]:::foreman

    R4["📊 VIEWER (Inversor / Auditor Externo)<br/>• Existencias & Stock Total de Hacienda<br/>• Tablero de Mando & Croquis de Potreros<br/>• Proyecciones de Salida a Faena<br/>• Descarga de Reportes CSV"]:::viewer
```

---

## 2. Descripción Detallada de Perfiles

### 👑 1. OWNER (Dueño / Gerente General)
* **Perfil**: Titular de la explotación, socios gerentes o administradores financieros.
* **Privilegios**: **Acceso Absoluto (Superusuario de la Estancia)**.
* **Exclusividad**:
  * Es el **único rol** autorizado para ver y modificar las cotizaciones del Mercado Agroganadero (`/api/economics/market-prices`).
  * Conoce el valor total patrimonial del rodeo en pie, márgenes brutos por lote y costo por kilo producido.
  * Realiza backups de datos, contrata o cambia planes de suscripción y gestiona las cuentas de los demás empleados.

### 🩺 2. VET (Veterinario / Asesor Técnico)
* **Perfil**: Médico veterinario acreditado o encargado de sanidad animal.
* **Privilegios**: Dominio sanitario, farmacología y bienestar animal.
* **Responsabilidades Clave**:
  * Registra aplicaciones de antibióticos, desparasitaciones y vacunas.
  * Supervisa el **semáforo de carencia sanitaria** para evitar infracciones ante SENASA.
  * Autoriza y emite **Guías de Despacho (DTe)** tras constatar que la tropa está libre de residuos farmacológicos.
* **Restricción**: **No tiene acceso a los márgenes financieros ni a la facturación de la empresa**.

### 🤠 3. FOREMAN (Capataz / Personal de Manga)
* **Perfil**: Encargado de campo, puestero o personal operativo en corrales.
* **Privilegios**: Operaciones dinámicas de manejo físico del ganado.
* **Herramientas de Trabajo**:
  * Diseñado específicamente para utilizar la interfaz **Modo Manga Táctil** con una sola mano desde tablets o celulares resistentes.
  * Registra pesadas individuales, asigna caravanas RFID, asienta nacimientos (+1) y muertes (-1) con causa.
  * Traslada lotes de un potrero a otro.
* **Restricción**: **No puede alterar precios, ni dar de baja cuentas, ni visualizar balances económicos**.

### 📊 4. VIEWER (Inversor / Auditor / Propietario Pasivo)
* **Perfil**: Inversores capitalistas, auditores contables, bancos financiadores o consignatarios.
* **Privilegios**: **Solo Lectura (Read-Only)**.
* **Capacidades**:
  * Puede consultar en tiempo real cuántas cabezas existen, cómo están distribuidas en el croquis 2D y qué proyecciones de faena estima el sistema.
  * Descarga planillas oficiales de inventario en CSV.
* **Restricción**: **Cualquier intento de emitir `POST`, `PUT` o `DELETE` es rechazado de inmediato con HTTP 403 Forbidden**.

---

## 3. Matriz Completa de Endpoints & Permisos HTTP

Configurada a nivel declarativo en [SecurityConfig.java](file:///e:/Projecto1/src/main/java/com/agrostock/security/SecurityConfig.java):

| Método HTTP | Ruta de API REST | OWNER | VET | FOREMAN | VIEWER |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `GET` | `/api/economics/**` | ✅ | ❌ | ❌ | ❌ |
| `PUT` | `/api/economics/market-prices/{cat}` | ✅ | ❌ | ❌ | ❌ |
| `GET` | `/api/tenants/**` | ✅ | ❌ | ❌ | ❌ |
| `GET` | `/api/users/**` | ✅ | ❌ | ❌ | ❌ |
| `POST`| `/api/users/**` | ✅ | ❌ | ❌ | ❌ |
| `PATCH`| `/api/users/**` | ✅ | ❌ | ❌ | ❌ |
| `DELETE`| `/api/users/**` | ✅ | ❌ | ❌ | ❌ |
| `GET` | `/api/backup/**` | ✅ | ❌ | ❌ | ❌ |
| `GET` | `/api/health-events/**` | ✅ | ✅ | ❌ | ❌ |
| `POST` | `/api/health-events/**` | ✅ | ✅ | ❌ | ❌ |
| `GET` | `/api/supplies/**` | ✅ | ✅ | ❌ | ❌ |
| `POST` | `/api/supplies/**` | ✅ | ✅ | ❌ | ❌ |
| `POST` | `/api/dispatches/**` | ✅ | ✅ | ❌ | ❌ |
| `GET` | `/api/dispatches/**` | ✅ | ✅ | ✅ | ✅ |
| `POST` | `/api/batches/move` | ✅ | ❌ | ✅ | ❌ |
| `POST` | `/api/batches/quick-counter` | ✅ | ❌ | ✅ | ❌ |
| `POST` | `/api/animals/*/weigh` | ✅ | ❌ | ✅ | ❌ |
| `POST` | `/api/animals` | ✅ | ❌ | ✅ | ❌ |
| `PUT` | `/api/animals/**` | ✅ | ❌ | ✅ | ❌ |
| `DELETE`| `/api/animals/**` | ✅ | ❌ | ✅ | ❌ |
| `GET` | `/api/animals/**` | ✅ | ✅ | ✅ | ✅ |
| `GET` | `/api/batches/**` | ✅ | ✅ | ✅ | ✅ |
| `GET` | `/api/paddocks/**` | ✅ | ✅ | ✅ | ✅ |
| `GET` | `/api/intelligence/**` | ✅ | ✅ | ✅ | ✅ |
| `GET` | `/api/reports/**` | ✅ | ✅ | ✅ | ✅ |
| `GET` | `/api/summary/**` | ✅ | ✅ | ✅ | ✅ |

---

## 4. Códigos de Respuesta y Diagnóstico de Seguridad

1. **`401 Unauthorized`**:
   * Ocurre cuando la petición no incluye el encabezado `Authorization: Bearer <token>`, el token ha vencido (> 15 min) o la firma criptográfica es inválida.
   * **Acción sugerida para el cliente**: Invocar automáticamente el endpoint `/api/auth/refresh` con la cookie de refresco.
2. **`403 Forbidden`**:
   * Ocurre cuando el usuario está debidamente autenticado pero su rol no posee los privilegios requeridos para esa operación (por ejemplo, si un `FOREMAN` intenta modificar precios de mercado o un `VIEWER` intenta pesar un animal).
   * **Acción sugerida para el cliente**: Mostrar notificación en UI advirtiendo falta de permisos de rol.
3. **`429 Too Many Requests`**:
   * Ocurre cuando se superan los 5 intentos fallidos consecutivos en `/api/auth/login`.
   * **Acción sugerida para el cliente**: Notificar tiempo de espera (15 minutos) antes de permitir nuevos intentos de login.
