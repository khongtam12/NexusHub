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
| Python AI | Uvicorn reloads the bind-mounted `app` package |
| Go Message | Air recompiles and restarts the process |
| Next.js Web | Next.js HMR updates the browser |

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
