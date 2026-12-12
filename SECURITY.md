# Security Policy

## Supported deployment scope

This repository is an educational engineering portfolio project. It is not currently certified or represented as a production-ready public API gateway.

## Reporting a vulnerability

Please use GitHub's private vulnerability reporting / Security Advisories for this repository where available. Do not publish credentials, exploit payloads, or sensitive operational details in a public issue.

## Trust boundaries and known limitations

- The demo route is intentionally public. Its X-Client-Id header is caller-controlled and must not be treated as an authenticated identity.
- Administrative APIs use one environment-configured in-memory HTTP Basic account. This is a minimal demo control, not a multi-user identity system, account lifecycle, MFA, or enterprise SSO.
- HTTP Basic must only be used over TLS outside localhost. TLS termination, certificate management, and ingress access controls are deployment responsibilities.
- The local fallback is bounded and process-local. During Redis failure, separate replicas can each admit traffic independently; do not interpret fallback mode as globally consistent enforcement.
- Redis authentication and a restricted PostgreSQL application role are configured for the documented deployment profiles. Production still requires managed secrets, Redis ACLs/network isolation, backups, schema migration management, monitoring, and an operational incident process.
- The repository's CI checks are automated safeguards, not a penetration test or guarantee that dependencies are vulnerability-free.

## Secure deployment checklist

- [ ] Use unique secrets from a secret manager; never commit .env.
- [ ] Terminate TLS and prevent direct public access to backend, Redis, and PostgreSQL.
- [ ] Integrate trusted API identity and derive rate-limit keys from verified credentials.
- [ ] Use Redis ACLs/TLS and a least-privilege PostgreSQL role.
- [ ] Use schema migrations and review changes before deployment.
- [ ] Monitor Redis fallback rate, 429 rate, latency, and service health.
- [ ] Review dependency alerts and container image updates regularly.
