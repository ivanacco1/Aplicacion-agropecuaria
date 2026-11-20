# 🔐 Autenticación JWT & Seguridad Empresarial

## 1. Arquitectura de Tokens Duales (Access Token + Refresh Token)

Para conciliar la alta seguridad con una experiencia de usuario fluida tanto en campo como en oficina, **AgroStock** implementa una estrategia de **tokens duales**:

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuario (Navegador / App Campo)
    participant GW as Spring Boot Backend
    participant DB as PostgreSQL Multi-Tenant

    Note over U,GW: Flujo de Inicio de Sesión
    U->>GW: POST /api/auth/login { email, password }
    GW->>DB: Consulta usuario y verifica BCrypt Hash
    DB-->>GW: OK (Usuario activo, Rol OWNER)
    GW->>GW: Genera Access Token (15 min) y Refresh Token (30 días)
    GW-->>U: HTTP 200 OK<br/>Body: { access_token, role, tenant_id }<br/>Set-Cookie: agrostock_refresh_token (HttpOnly, Secure)

    Note over U,GW: Flujo de Peticiones Operativas
    U->>GW: GET /api/animals<br/>Header: Authorization: Bearer <access_token>
    GW->>GW: Valida firma JWT & extrae tenant_id
    GW->>DB: Consulta con RLS activo
    DB-->>GW: Datos del rodeo
    GW-->>U: HTTP 200 OK (Listado de animales)

    Note over U,GW: Flujo de Renovación Automática (Token Expirado)
    U->>GW: GET /api/animals (Token expirado -> 401)
    U->>GW: POST /api/auth/refresh (Cookie enviada automáticamente)
    GW->>GW: Valida Refresh Token y busca usuario activo
    GW->>GW: Emite nuevo Access Token (15 min)
    GW-->>U: HTTP 200 OK { access_token, expires_in: 900 }
```

### Especificaciones de Tokens

| Atributo | Access Token | Refresh Token |
| :--- | :--- | :--- |
| **Vida Útil** | **15 minutos** (900,000 ms) | **30 días** (2,592,000,000 ms) |
| **Ubicación de Almacenamiento** | Memoria volátil del cliente (JavaScript State) | **Cookie HTTP** `HttpOnly, Secure, SameSite=Lax` |
| **Mecanismo de Envío** | Encabezado `Authorization: Bearer <token>` | Automático por el navegador en `/api/auth/refresh` |
| **Vulnerabilidad a XSS** | Inmune a persistencia (se borra al refrescar) | **100% Protegido** (inaccesible para JavaScript) |
| **Vulnerabilidad a CSRF** | Inmune (no usa cookies para peticiones de API) | Mitigado con política `SameSite` y ruta restringida |

---

## 2. Estructura del JWT y Claims

Los tokens son generados y firmados mediante **HMAC-SHA256** utilizando la biblioteca **JJWT 0.12.6** en la clase [JwtTokenProvider.java](file:///e:/Projecto1/src/main/java/com/agrostock/security/JwtTokenProvider.java).

### Carga Útil (Payload) del Access Token:
```json
{
  "sub": "10000000-0000-0000-0000-000000000001",
  "tenant_id": "00000000-0000-0000-0000-000000000001",
  "email": "owner@agrostock.com",
  "role": "OWNER",
  "establishment": "Establecimiento Don Pedro",
  "iat": 1732104000,
  "exp": 1732104900
}
```

* `sub`: UUID del usuario autenticado.
* `tenant_id`: Identificador de la estancia para aislamiento estricto.
* `role`: Rol RBAC (`OWNER`, `VET`, `FOREMAN`, `VIEWER`).
* `establishment`: Nombre visible del establecimiento ganadero.

---

## 3. Endpoints del Controlador de Autenticación (`/api/auth`)

Controlador implementado en [AuthController.java](file:///e:/Projecto1/src/main/java/com/agrostock/controller/AuthController.java) y [AuthService.java](file:///e:/Projecto1/src/main/java/com/agrostock/service/AuthService.java):

### 3.1 `POST /api/auth/login`
Autentica al usuario contra la base de datos comparando el hash de contraseña con **BCrypt**.

* **Request Body**:
  ```json
  {
    "email": "owner@agrostock.com",
    "password": "password123"
  }
  ```
* **Response `200 OK`**:
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expiresIn": 900,
    "userId": "10000000-0000-0000-0000-000000000001",
    "tenantId": "00000000-0000-0000-0000-000000000001",
    "email": "owner@agrostock.com",
    "role": "OWNER",
    "establishmentName": "Establecimiento Don Pedro"
  }
  ```
* **Encabezado Set-Cookie**:
  ```http
  Set-Cookie: agrostock_refresh_token=eyJhbG...; Path=/api/auth; Max-Age=2592000; HttpOnly; SameSite=Lax
  ```

---

### 3.2 `POST /api/auth/refresh`
Emite un nuevo Access Token sin requerir que el usuario vuelva a ingresar sus credenciales.

* **Requisitos**: La cookie `agrostock_refresh_token` debe viajar en la petición HTTP.
* **Response `200 OK`**:
  ```json
  {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "expiresIn": 900,
    "userId": "10000000-0000-0000-0000-000000000001",
    "tenantId": "00000000-0000-0000-0000-000000000001",
    "email": "owner@agrostock.com",
    "role": "OWNER",
    "establishmentName": "Establecimiento Don Pedro"
  }
  ```

---

### 3.3 `POST /api/auth/logout`
Invalida la sesión del cliente eliminando la cookie de refresco (`Max-Age=0`).

* **Response `200 OK`**:
  ```json
  {
    "message": "Sesión finalizada exitosamente"
  }
  ```

---

### 3.4 `POST /api/auth/register-establishment`
Aprovisiona en una sola transacción atómica un nuevo Tenant y su usuario administrador inicial con rol `OWNER`.

* **Request Body**:
  ```json
  {
    "establishmentName": "Cabaña La Tranquera",
    "email": "gerencia@latranquera.com",
    "password": "PasswordFuerte2026!",
    "fullName": "Martín Güemes",
    "renspa": "02.045.0.01234/00"
  }
  ```
* **Response `201 Created`**: Retorna el token de acceso inicial e inicia la sesión automáticamente.

---

### 3.5 `GET /api/auth/me`
Permite a la aplicación frontend consultar en cualquier momento la identidad y los permisos del usuario activo.

* **Encabezado**: `Authorization: Bearer <access_token>`
* **Response `200 OK`**:
  ```json
  {
    "userId": "10000000-0000-0000-0000-000000000001",
    "tenantId": "00000000-0000-0000-0000-000000000001",
    "email": "owner@agrostock.com",
    "fullName": "Juan Pedro Hernandez (Dueño)",
    "role": "OWNER",
    "establishmentName": "Establecimiento Don Pedro",
    "active": true
  }
  ```

---

## 4. Cadena de Filtros de Spring Security 6

En [SecurityConfig.java](file:///e:/Projecto1/src/main/java/com/agrostock/security/SecurityConfig.java):

```java
http
    .csrf(AbstractHttpConfigurer::disable)
    .cors(cors -> cors.configurationSource(corsConfigurationSource()))
    .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
    .addFilterAfter(tenantFilter, JwtAuthenticationFilter.class);
```

1. **Sesión Stateless**: El servidor no retiene `HttpSession` en memoria RAM, lo que permite escalar horizontalmente a múltiples réplicas en Kubernetes o Docker Swarm sin necesidad de Sticky Sessions o Redis Session Store.
2. **CORS Configurado**: Restringido a orígenes web autorizados (`localhost`, `127.0.0.1`, `*.trycloudflare.com`) con credenciales controladas.

---

## 5. Mitigación de Fuerza Bruta & Rate Limiting (`LoginRateLimiter`)

Para proteger el endpoint crítico `/api/auth/login` contra ataques de diccionario y fuerza bruta, se implementó [LoginRateLimiter.java](file:///e:/Projecto1/src/main/java/com/agrostock/security/LoginRateLimiter.java):

```mermaid
flowchart TD
    Req["Petición POST /api/auth/login"] --> Check{"¿IP o Cuenta Bloqueada?"}
    Check -- Sí --> Block["HTTP 429 Too Many Requests<br/>(Bloqueo temporal de 15 minutos)"]
    Check -- No --> Auth{"Validación de Credenciales"}
    Auth -- Credenciales Correctas --> Reset["Reinicia contador de intentos<br/>Genera Access & Refresh Token"]
    Auth -- Fallo (Password/Email incorrecto) --> Inc["Incrementa intentos fallidos (+1)"]
    Inc --> OverLimit{"¿Intentos >= 5 en 1 minuto?"}
    OverLimit -- Sí --> Lock["Activa Bloqueo por 15 min"]
    OverLimit -- No --> Fail["HTTP 401 Unauthorized"]
```

* **Umbral**: Máximo **5 intentos fallidos** por ventana de 60 segundos por IP o email.
* **Penalización**: Bloqueo estricto de **15 minutos** (HTTP 429 `Too Many Requests`).
* **Soporte de Proxies & CDN**: Detecta automáticamente `CF-Connecting-IP` (Cloudflare) y `X-Forwarded-For`.

---

## 6. Cabeceras de Seguridad HTTP (Defense in Depth)

En [SecurityConfig.java](file:///e:/Projecto1/src/main/java/com/agrostock/security/SecurityConfig.java) se inyectan cabeceras de respuesta que neutralizan vulnerabilidades web clásicas:

| Cabecera HTTP | Valor | Propósito de Seguridad |
| :--- | :--- | :--- |
| **`X-Frame-Options`** | `DENY` | Previene ataques de **Clickjacking** impidiendo que la aplicación sea embebida en iframes externos. |
| **`X-Content-Type-Options`** | `nosniff` | Obliga al navegador a respetar estrictamente los tipos MIME, previniendo ejecución de scripts encubiertos. |
| **`X-XSS-Protection`** | Activada por defecto | Filtro nativo del navegador ante inyecciones de secuencias de comandos cruzados. |
| **CORS** | Orígenes específicos | Restringe acceso entre dominios a `localhost` y `*.trycloudflare.com` con `maxAge: 3600s`. |

---

## 7. Gestión de Usuarios y Equipo del Establecimiento (`/api/users`)

El módulo [UserController.java](file:///e:/Projecto1/src/main/java/com/agrostock/controller/UserController.java) y [UserService.java](file:///e:/Projecto1/src/main/java/com/agrostock/service/UserService.java) proporciona endpoints protegidos con `@PreAuthorize("hasRole('OWNER')")`:

| Método | Endpoint | Descripción | Restricciones de Seguridad |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/users` | Lista colaboradores del establecimiento activo. | Solo rol OWNER. |
| `POST` | `/api/users` | Da de alta un nuevo colaborador con rol RBAC. | Valida email único y contraseña $\ge 8$ caracteres. |
| `PATCH` | `/api/users/{id}/toggle-status` | Suspende o reactiva un usuario. | El Dueño no puede desactivar su propia cuenta. |
| `DELETE` | `/api/users/{id}` | Elimina un colaborador del campo. | El Dueño no puede eliminarse a sí mismo. |

---

## 8. Cuentas de Prueba Pre-Cargadas & Modo Producción

El sistema inicializa automáticamente las siguientes cuentas semilla para pruebas y auditoría (contraseña: `password123`):

* 👑 **Dueño**: `owner@agrostock.com` (Rol `OWNER`)
* 🩺 **Veterinaria**: `vet@agrostock.com` (Rol `VET`)
* 🤠 **Capataz**: `capataz@agrostock.com` (Rol `FOREMAN`)
* 📊 **Inversor**: `inversor@agrostock.com` (Rol `VIEWER`)

> [!IMPORTANT]
> Al desplegar la aplicación en internet mediante túneles (ej. [iniciar_con_cloudflare.bat](file:///e:/Projecto1/iniciar_con_cloudflare.bat)), el flag `--security.auto-dev-auth=false` se aplica de forma obligatoria, forzando autenticación real obligatoria para cualquier usuario antes de acceder a los datos.
