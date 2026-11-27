# hardwareguru-simulador

Microservicio core de **HardwareGuru** (Repositorio 1). Ejecuta la lógica matemática para calcular el consumo energético estimado y el cuello de botella entre CPU y GPU, y gestiona la persistencia del historial de configuraciones (builds) de los usuarios en PostgreSQL.

> Proyecto universitario · Curso de Microservicios · Repo 1 de 7

---

## 1. Tecnologías

* **Lenguaje:** Java 17
* **Framework:** Spring Boot 4.1.2 (Spring Web + Spring Data JPA / Hibernate)
* **Comunicación gRPC:** `net.devh:grpc-server-spring-boot-starter` (`3.1.0.RELEASE`)
* **Base de Datos:** PostgreSQL (`hardwareguru_sim`)
* **Testing y Cobertura:** JUnit 5 + Mockito + JaCoCo (`0.8.11`)
* **Build, Contenedores y CI/CD:** Maven, Docker (multi-stage), Docker Compose y GitHub Actions

---

## 2. Arquitectura y Comunicación

El microservicio opera de forma **híbrida**:

* **gRPC (`:9090`) — Interfaz principal interna:** Consumida por el **API Gateway (NestJS)** y el **MCP Server (Node.js)** para simulaciones y gestión completa de builds.
* **REST (`:8081`) — Interfaz HTTP interna:** Expone endpoints de cálculo y CRUD de builds (`/api/simulador/**`).
* **Autenticación:** Delegada al API Gateway (BFF). El servicio recibe la identidad del usuario a través de `user_id` (en gRPC) o del header `x-user-id` (en REST).
* **Base de Datos Aislada:** Conexión exclusiva a PostgreSQL (`hardwareguru_sim`, tabla `simulaciones`).

---

## 3. Contrato gRPC (`src/main/proto/simulator.proto`)

Todos los métodos están implementados en `SimulatorServiceImpl`:

| RPC | Request / Response | Descripción |
| :--- | :--- | :--- |
| `SimularRendimiento` | `SimulacionRequest` → `SimulacionResponse` | Recibe TDP y puntajes benchmark de CPU/GPU, potencia de fuente, resolución y `user_id`. Calcula consumo, cuello de botella y estado (`Óptimo`, `Desbalanceado`, `Riesgo Crítico`). Si `user_id` es válido (distinto de vacío o `"0"`), guarda el registro en BD. |
| `GuardarBuild` | `GuardarBuildRequest` → `GuardarBuildResponse` | Persiste una build con IDs de catálogo (campos `1–9`, retrocompatibles con el API Gateway) y campos opcionales de nombres y métricas (`10–19`). Devuelve `build_id`, `success` y `mensaje`. |
| `ListarBuilds` | `ListarBuildsRequest` → `ListarBuildsResponse` | Recibe `user_id` y devuelve todas las builds guardadas del usuario (`repeated BuildDetalle`). |
| `EliminarBuild` | `EliminarBuildRequest` → `EliminarBuildResponse` | Recibe `build_id` y `user_id`. Valida existencia y propiedad antes de eliminar el registro. |

### Códigos de error gRPC devueltos
* `INVALID_ARGUMENT`: Parámetros faltantes, IDs no numéricos, TDP negativo o scores/PSU `<= 0`.
* `NOT_FOUND`: `build_id` inexistente al eliminar.
* `PERMISSION_DENIED`: Intento de eliminar una build perteneciente a otro `user_id`.
* `INTERNAL`: Error inesperado al operar con PostgreSQL.

> **Nota para el API Gateway (`hardwareguru-api-gateway`):** Los campos `1–9` de `GuardarBuildRequest` mantienen total retrocompatibilidad. Para habilitar `ListarBuilds` y `EliminarBuild` en el Gateway, copiar `src/main/proto/simulator.proto` en `src/common/proto/simulator.proto` y `src/simulador/proto/simulator.proto`.

---

## 4. Endpoints REST (`:8081`)

| Método | Ruta | Descripción |
| :--- | :--- | :--- |
| `POST` | `/api/simulador/calcular` | Ejecuta el cálculo de consumo y cuello de botella por HTTP. |
| `POST` | `/api/simulador/builds` | Guarda una build completa (lee `x-user-id` del header o `userId` del body). |
| `GET` | `/api/simulador/builds/{userId}` | Lista todas las builds guardadas de un usuario. |
| `DELETE` | `/api/simulador/builds/{id}` | Elimina una build por su ID. |

---

## 5. Lógica Matemática

* **Consumo Total Estimado:**
  $$\text{Consumo Total (W)} = \text{TDP}_{\text{CPU}} + \text{TDP}_{\text{GPU}} + 50\text{W}$$
  *(Los 50W cubren el consumo base de placa madre, RAM y ventiladores).*
* **Evaluación de Fuente (`Riesgo Crítico`):** Se dispara si el consumo total supera el **85%** de la potencia nominal de la fuente ($\text{Consumo Total} > \text{PSU} \times 0.85$).
* **Cuello de Botella:** Se calcula a partir del ratio $\text{ratio} = \frac{\text{cpuScore}}{\text{gpuScore}}$ según la resolución:
  * **1080p:** rango balanceado `[0.75, 1.25]`
  * **1440p (u otra):** rango balanceado `[0.85, 1.15]`
  * Si $\text{ratio} < \text{límite inferior}$ → cuello por **CPU**: $\text{round}((1 - \text{ratio}) \times 100)\%$.
  * Si $\text{ratio} > \text{límite superior}$ → cuello por **GPU**: $\text{round}((1 - \frac{1}{\text{ratio}}) \times 100)\%$.
  * El porcentaje se topa en `100%`. Si supera `15%` (y la fuente está en rango seguro), el estado es `Desbalanceado`; en caso contrario, `Óptimo`.

---

## 6. Configuración (`application.properties`)

La configuración reside en `src/main/resources/application.properties`:

```properties
server.port=8081
grpc.server.port=9090

spring.datasource.url=jdbc:postgresql://localhost:5432/hardwareguru_sim
spring.datasource.username=postgres
spring.datasource.password=adminpassword

spring.jpa.hibernate.ddl-auto=update
```

---

## 7. Cómo Ejecutarlo Localmente

**Requisitos:** Java 17 (JDK), Maven Wrapper (`mvnw`) y Docker Desktop.

1. **Levantar PostgreSQL (`hg_postgres` en `:5432`):**
   ```bash
   docker compose up -d
   ```

2. **Generar clases Protobuf y compilar:**
   ```bash
   # Windows
   .\mvnw.cmd clean compile

   # Linux / macOS
   ./mvnw clean compile
   ```

3. **Iniciar el servidor:**
   ```bash
   # Windows
   .\mvnw.cmd spring-boot:run

   # Linux / macOS
   ./mvnw spring-boot:run
   ```
   Hibernate creará/actualizará la tabla `simulaciones` y el servicio quedará escuchando en **gRPC `:9090`** y **REST `:8081`**.

---

## 8. Tests, Cobertura, Docker y CI/CD

### Pruebas Unitarias y Cobertura (JaCoCo)
Las pruebas unitarias (`SimulatorServiceImplTest` y `SimulatorControllerTest`) corren de forma aislada con **JUnit 5 + Mockito** sin requerir una base de datos activa:

```bash
# Windows
.\mvnw.cmd clean test

# Linux / macOS
./mvnw clean test
```

* **Cobertura actual:** **90%** en instrucciones y **74%** en ramas (superando el umbral mínimo del 60%).
* **Reporte HTML:** Se genera automáticamente en `target/site/jacoco/index.html`.

### Construcción de Imagen Docker
El `Dockerfile` utiliza un build *multi-stage* (`maven:3.9.9-eclipse-temurin-17` → `eclipse-temurin:17-jre-alpine`) que compila automáticamente `simulator.proto` y empaqueta el JAR final exponiendo los puertos `8081` y `9090`:

```bash
docker build -t hardwareguru-simulador:latest .
```

### Pipeline CI/CD (GitHub Actions)
Definido en `.github/workflows/ci.yml`. En cada `push` o `pull_request` hacia `main`, `master` o `develop`, el pipeline configura Java 17, ejecuta `./mvnw clean test` (generando el reporte JaCoCo) y valida la construcción de la imagen Docker.

---

## 9. Estructura del Proyecto

```text
hardwareguru-simulador/
├── .github/
│   └── workflows/
│       └── ci.yml                                   # Pipeline CI/CD (tests + Docker build)
├── src/
│   ├── main/
│   │   ├── java/com/hardwareguru/simulator/
│   │   │   ├── SimulatorApplication.java            # Punto de entrada Spring Boot
│   │   │   ├── controller/
│   │   │   │   └── SimulatorController.java         # Endpoints REST (:8081)
│   │   │   ├── dto/
│   │   │   │   ├── GuardarBuildRequest.java         # DTO REST para guardar builds
│   │   │   │   └── SimulacionRestRequest.java       # DTO REST para simulaciones
│   │   │   ├── model/
│   │   │   │   └── Simulacion.java                  # Entidad JPA (tabla simulaciones)
│   │   │   ├── repository/
│   │   │   │   └── SimulacionRepository.java        # Repositorio Spring Data JPA
│   │   │   └── service/
│   │   │       └── SimulatorServiceImpl.java        # Servicio gRPC (:9090) y algoritmos
│   │   ├── proto/
│   │   │   └── simulator.proto                      # Contrato gRPC (4 RPCs)
│   │   └── resources/
│   │       └── application.properties               # Configuración de puertos y BD
│   └── test/
│       └── java/com/hardwareguru/simulator/
│           ├── controller/
│           │   └── SimulatorControllerTest.java     # Tests unitarios REST
│           └── service/
│               └── SimulatorServiceImplTest.java    # Tests unitarios gRPC y lógica
├── .dockerignore
├── Dockerfile                                       # Imagen multi-stage Java 17
├── docker-compose.yml                               # PostgreSQL local (hg_postgres)
├── pom.xml                                          # Dependencias, Protobuf y JaCoCo
└── README.md
```

---

## 10. Checklist de Avance

* [x] Inicializar Spring Boot con JPA y PostgreSQL.
* [x] Configurar plugins de compilación gRPC (`protobuf-maven-plugin`) en `pom.xml`.
* [x] Definir contrato completo `simulator.proto` (`SimularRendimiento`, `GuardarBuild`, `ListarBuilds`, `EliminarBuild`).
* [x] Implementar los 4 RPCs gRPC y validaciones defensivas en `SimulatorServiceImpl`.
* [x] Configurar entidad `Simulacion` (IDs + nombres + métricas) y `SimulacionRepository`.
* [x] Implementar endpoints REST complementarios en `SimulatorController` (`:8081`).
* [x] Levantar base de datos aislada vía Docker Compose.
* [x] Implementar tests unitarios (JUnit 5 / Mockito) superando el 60% de cobertura con JaCoCo (90% instrucciones / 74% ramas).
* [x] Crear `Dockerfile` (multi-stage) y `.dockerignore`.
* [x] Configurar pipeline CI/CD (GitHub Actions).