# Shortlist

A personal placement tracker built with Java 21, Spring Boot, JDBC, H2 and a responsive HTML/CSS/JavaScript frontend. Create an account, add applications, filter by stage, search by company or role, and track interviews and offers.

## Run locally

Install JDK 21 and Maven 3.9+, then run from the project root.

```sh
mvn clean package
java -jar target/shortlist-1.0.0.jar
```

Open [localhost:8080](http://localhost:8080) and choose **Create account**. Use an email address and a password of at least 10 characters, up to 72 UTF-8 bytes. No seeded accounts or external database are required. The database persists under `./data` relative to the launch directory.

Run `mvn test` for the in-memory integration test. It exercises authentication, token rotation, session revocation, access control and application management.

## Authentication

- BCrypt hashes passwords at cost 12. Nimbus signs 15-minute HS256 JWTs. The API checks signature, issuer, audience, expiration and active session ownership.
- An opaque refresh token lasts seven days. The database stores a SHA-256 digest. Refresh replaces the session and both tokens. Logout revokes the session.
- Both cookies are HttpOnly, SameSite=Strict and scoped to /api. HTTPS requests set Secure. The frontend retries once after refreshing an expired access token.
- State-changing requests require the custom header `X-Shortlist: 1`. Keep cross-origin requests disabled.
- By default a random signing key is generated at startup. Existing sessions can refresh after restart. To persist the signing key, supply a private base64-encoded random key of at least 32 decoded bytes via the JWT_SECRET environment variable. Keep it out of source control.

## API

Send JSON with cookies enabled. All routes below are relative to /api.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | /auth/register | Create account and sign in with email and password |
| POST | /auth/login | Start a session |
| GET | /auth/me | Return the signed-in email |
| POST | /auth/refresh | Rotate cookies |
| POST | /auth/logout | Revoke session and clear cookies |
| GET | /jobs | List your applications |
| POST | /jobs | Add an application |
| PUT | /jobs/{id} | Replace your application details |
| DELETE | /jobs/{id} | Delete your application |

Example application body

```json
{"company":"Example","role":"Java intern","stage":"Applied","applied":"2026-12-13"}
```

Valid stages are Applied, Assessment, Interview, Offer and Closed.

## Deployment scope

This is a local demo bound to loopback. Before public deployment, configure HTTPS, request limits and login throttling, review dependencies, and arrange database backups. Email verification and password recovery are outside this demo.
