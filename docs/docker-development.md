# Docker development workflow

The project uses two Compose files:

- `docker-compose.yml` contains runtime services, networking, environment, and
  resource limits.
- `docker-compose.dev.yml` adds automatic source update behavior.

## Start development mode

```powershell
docker compose `
  -f docker-compose.yml `
  -f docker-compose.dev.yml `
  up --build --watch
```

Keep that foreground command running while editing code. Alternatively, start
the stack in the background and keep the watcher open in a second terminal:

```powershell
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d --build
docker compose -f docker-compose.yml -f docker-compose.dev.yml watch --no-up
```

## Update behavior

| Service type | Behavior after a source change |
| --- | --- |
| Java / Spring Boot | Compose rebuilds and restarts only the changed service |
| Python AI | Compose syncs changed files and restarts Uvicorn |
| Go Message | Air recompiles and restarts the process |
| Next.js Web | Webpack dev server provides HMR without Turbopack's high memory spike |

Java rebuild is intentionally used instead of a source bind mount. Spring Boot
DevTools restarts when compiled classpath files change, but it does not compile
mounted Java source by itself. Compose Watch is slower than HMR but reliable.

Changes to a Java `pom.xml` or AI `requirements.txt` rebuild the corresponding
image. If frontend dependencies change, recreate its anonymous volumes:

```powershell
docker compose -f docker-compose.yml -f docker-compose.dev.yml `
  up -d --build --renew-anon-volumes web
```

## Runtime mode

To run immutable runtime images without watching source:

```powershell
docker compose up -d --build
```

Do not combine runtime and development commands in the same terminal session.
# Production port isolation

The base Compose file publishes infrastructure and selected service ports to
support local debugging and hybrid local/Docker development. Do not deploy the
base file by itself on a public host because direct service calls bypass API
Gateway authentication and RBAC.

Use the production hardening overlay when deploying the full stack:

```powershell
docker compose `
  -f docker-compose.yml `
  -f docker-compose.prod.yml `
  up -d
```

The production overlay:

- publishes only the Web application and API Gateway;
- keeps databases, queues, search engines and backend services on
  `nexushub-net` only;
- enables action-level RBAC enforcement at the Gateway;
- keeps tenant-lock enforcement enabled.

To inspect a production database, use a temporary SSH tunnel or execute the
database client inside the Docker network. Do not add permanent public database
ports back to the production overlay.
