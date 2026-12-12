# Distributed Rate Limiter & API Gateway

[![CI](https://github.com/srimannarayanavarmaracha/distributed-rate-limiter-gateway/actions/workflows/ci.yml/badge.svg)](https://github.com/srimannarayanavarmaracha/distributed-rate-limiter-gateway/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-Lua_Scripts-DC382D?style=flat-square&logo=redis&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue?style=flat-square)

A Java 21 / Spring Boot service demonstrating distributed request admission control with atomic Redis Lua scripts, token-bucket and sliding-window algorithms, and a bounded process-local fallback when Redis is unavailable. A React + TypeScript console provides a traffic simulator and authenticated rule management.

> **Scope:** This is an engineering portfolio project and local demonstration, not a certified production gateway. See SECURITY.md for trust boundaries and deployment limitations.

## Engineering capabilities

- **Atomic distributed decisions:** Redis Lua scripts perform each token-bucket or sliding-window decision in one server-side operation.
- **Two algorithms:** Token Bucket permits controlled bursts; Sliding Window Log enforces a rolling request count with memory proportional to requests in the window.
- **Degraded-mode behavior:** Redis failures switch to a bounded Caffeine-backed local cache (maximum 50,000 keys, 10-minute access expiry). This protects process memory, but local fallback is per-instance and does **not** preserve a global limit across replicas.
- **Administrative authorization:** Stateless HTTP Basic authentication protects rule CRUD, the metrics summary, and non-public Actuator endpoints. The configured password is BCrypt-encoded in memory.
- **Input constraints:** Rule names, path patterns, methods, capacity, refill rates, and windows are validated and bounded.
- **Operational response metadata:** X-RateLimit-* and Retry-After headers accompany rate-limit decisions; rejected requests return application/problem+json.
- **Container hardening:** Backend runs as non-root; frontend uses unprivileged nginx; service ports bind to loopback; app/data networks are separated; app containers drop capabilities and use read-only root filesystems.
- **CI quality gates:** Backend verification, frontend build, production dependency audit, and pull-request dependency review.

## Architecture

~~~mermaid
flowchart LR
    Client[Client / k6] --> Filter[RateLimitFilter]
    Filter --> Eval[RateLimitEvaluationService]
    Eval -->|Atomic Lua| Redis[(Redis)]
    Eval -->|Redis unavailable| Local[Bounded local fallback]
    Eval --> Rules[(PostgreSQL rule metadata)]
    Console[React Admin Console] -->|HTTP Basic| Admin[Protected rule and metrics APIs]
    Admin --> Rules
    Eval --> Metrics[Micrometer / Actuator]
~~~

## Algorithm trade-offs

| Dimension | Token Bucket | Sliding Window Log |
|---|---|---|
| State per client key | Constant-size Redis hash | Sorted-set entry per admitted request in window |
| Burst behavior | Allows bursts up to configured capacity | Enforces a strict rolling-window cap |
| Typical use | General APIs with controlled bursts | Endpoints requiring a strict rolling request count |
| Cost | Low state and constant-time script work | Higher state and work as request volume grows |

## Local development

### Prerequisites

- Docker Engine and Docker Compose v2
- Java 21 and Maven Wrapper (for running backend tests locally)
- Node.js 20 and npm (for running frontend checks locally)
- k6 (optional, for load tests)

### Start the stack

~~~bash
cp .env.example .env
# Edit .env and replace all example values with unique local passwords.
docker compose config
docker compose up --build
~~~

- Console: http://localhost:3000
- Demo endpoint: http://localhost:8080/api/v1/demo/resource
- Health: http://localhost:8080/actuator/health
- Rule management and metrics require the administrator credentials from .env.

The database bootstrap creates a separate ratelimiter_app login for the application; the PostgreSQL superuser password is not passed to the backend. The Postgres and Redis ports are published only on localhost for local debugging.

**Existing database volume:** the init script runs only when PostgreSQL initializes an empty data directory. If you already have a volume from an older version, create the application role manually or reset the volume only if its data is disposable. The command docker compose down -v deletes the persisted database and Redis data.

### Authenticated API examples

~~~bash
# Public demo route
curl -i http://localhost:8080/api/v1/demo/resource

# Administrative API (use values configured in .env)
curl -u "$RATELIMITER_ADMIN_USERNAME:$RATELIMITER_ADMIN_PASSWORD" \
  http://localhost:8080/api/v1/rules

# Send repeated requests using a demo partition key
for i in {1..7}; do
  curl -i -H "X-Client-Id: demo-client" \
    http://localhost:8080/api/v1/demo/resource
done
~~~

X-Client-Id is intentionally caller-controlled for the simulator; it is not an authenticated identity and can be spoofed. Do not use it as a security boundary. A real deployment should derive rate-limit identity from a validated API key, OAuth2/JWT principal, or another trusted identity provider. The application deliberately does not trust arbitrary X-Forwarded-For values.

## Security configuration

- /api/v1/demo/** is public to make the rate-limit behavior demonstrable.
- /api/v1/rules/**, /api/v1/metrics/**, and non-public /actuator/** require the configured ADMIN account.
- /actuator/health and /actuator/info are the only public Actuator endpoints.
- Admin passwords must be at least 16 characters and are supplied through environment variables. No production password is committed.
- The production Spring profile requires external PostgreSQL and Redis configuration, Redis authentication, and schema validation (ddl-auto: validate).
- HTTP Basic is appropriate here only for a small demonstration/admin surface. Put the service behind HTTPS and use a managed identity provider, secret manager, TLS, Redis ACLs, and a least-privilege database account for a real deployment.

See SECURITY.md for trust boundaries and reporting guidance.

## Verification

~~~bash
# Backend tests and verification
cd backend
./mvnw --batch-mode verify

# Frontend checks
cd ../frontend
npm ci
npm audit --omit=dev --audit-level=high
npm run build

# Optional load test
cd ..
k6 run load-tests/rate-limit-load.js
~~~

The load-test script is a reproducible workload generator, not a published performance result. Record machine specs, Redis topology, concurrency, duration, and percentile latency before making benchmark claims.

## Configuration

| Variable | Purpose |
|---|---|
| POSTGRES_ADMIN_PASSWORD | Local PostgreSQL bootstrap superuser password |
| DB_USER / DB_PASSWORD | Restricted application database login |
| RATELIMITER_ADMIN_USERNAME / RATELIMITER_ADMIN_PASSWORD | Console/API administrator credentials |
| REDIS_HOST / REDIS_PORT | Redis endpoint |
| REDIS_PASSWORD | Redis password for the production profile |
| RATELIMITER_REDIS_ENABLED | Enables distributed Redis evaluation |

## License

Licensed under the MIT License.
