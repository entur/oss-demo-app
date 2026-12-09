# oss-demo-app

A minimal Kotlin application for demonstrating the OSS dispatcher flow. It uses the JDK's built-in HTTP server, so it has no runtime dependencies.

| Endpoint | Response |
|---|---|
| `GET /` | `Hello from oss-demo-app` |
| `GET /health/liveness` | `200 OK` |
| `GET /health/readiness` | `200 OK` |

It listens on port `8080` (override with the `PORT` environment variable).

## Develop

```bash
./gradlew test
./gradlew run
```

## Image

```bash
docker build -t oss-demo-app .
docker run --rm -p 8080:8080 oss-demo-app
```

## About this demo

This repo is the **public** half of the demo. The workflow in `.github/workflows/pr.yml` tests the code and builds the image as an artifact. It does not push or deploy anything, and the repo has no GCP credentials. The **internal** half, `entur/oss-demo-app-internal`, holds the infrastructure (Platform Orchestrator manifests and the Helm chart).

The exercise is to connect the two with the OSS dispatcher, so that the image built here is deployed by a workflow in the internal repo.

## Licence

EUPL v1.2, see [LICENCE.md](LICENCE.md).
