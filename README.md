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

The exercise is divided into tasks that you can complete in order.

## Tasks - OSS Dispatcher

Below is a checklist of tasks to complete the demo. Please execute them in order, and keep a note of what is weird, hard, or confusing. We will use that feedback to improve the guide, flow and the dispatcher itself.

Feel free to ask questions during the exercise, but try to solve them yourself first. The goal is to see how new users experience the OSS dispatcher.

### Task 0: Get to know the application

This repo contains a very simple Kotlin application. It has no dependencies, and it runs on the JDK's built-in HTTP server.
You do not need to run the application locally, but navigate the files to get a feel for the contents of the repo.

Checklist:

- [ ] Check the workflow in `.github/workflows/pr.yml`. It runs tests and builds the image as an artifact used in the coming tasks.
- [ ] Ensure the workflow checks pass on this repo: https://github.com/entur/oss-demo-app/actions
- [ ] Verify that the image artifact is created: open a previous run in the Actions tab and find `oss-demo-app` under **Artifacts** on the run's summary page.

The rest of the tasks are divided into `public` and `internal` tasks. The public tasks are done in this repo, and the internal tasks are done in the internal repo, `entur/oss-demo-app-internal`.

### Task 1: (public) Add the deployment workflow

The deployment workflow runs when a PR is merged to `main`. The internal repo receives the dispatch and deploys the image to a GKE cluster.
The public repo does not have any GCP credentials, so that part is handed off to the internal repo through the **OSS Dispatcher**.

The dispatcher is a Cloud Run service. It receives the dispatch request with an OIDC token from the public repo and verifies the caller. It then reads the allowlist in the internal repo (through a GitHub App) and checks that this repo and workflow are allowed to dispatch. If the request is valid, it sends a `repository_dispatch` event to the internal repo.

This task adds a new workflow in this repo. `pr.yml` stays as it is.

Checklist:

- [ ] Create a new branch from main, e.g. `add-deploy-workflow`
- [ ] Add a new workflow file `.github/workflows/cd.yml`. It should:
  - run when something is pushed to `main`
  - build the image, the same way `pr.yml` does (same reusable workflow, same `image_name`, no GCP authentication). The image has to be built in the run that dispatches, because the internal repo downloads the artifact from that run, so it is built again here
  - have a second job that runs after the build and calls the shared dispatcher workflow `entur/gha-workflow-dispatch/.github/workflows/dispatch.yml`, pinned to the commit of release `v1.0.0` (`f9c34ffe71ac333ff70409e7be41bf7fe94fdaa6`)
  - give that job permission to mint an OIDC token (`id-token: write`), which is how the dispatcher verifies who is calling
  - send `workflow_type: build` and `target_repository: entur/oss-demo-app-internal`

The dispatch job takes two required inputs, `workflow_type` (which kind of event to send) and `target_repository` (the internal repo that receives it), and one optional input, `payload`, which you can leave out when the internal repo already knows which image to fetch. The `workflow_type` is sent as the `repository_dispatch` event type, so remember the value for the next task.

<details>
<summary>Solution: <code>.github/workflows/cd.yml</code></summary>

```yaml
name: CD

on:
  push:
    branches: [main]

jobs:
  docker-build:
    uses: entur/gha-docker/.github/workflows/build.yml@v1
    with:
      image_name: oss-demo-app
      authenticate: false # this repo has no GCP credentials

  trigger-downstream-cd:
    needs: [docker-build]
    permissions:
      id-token: write # Required to mint an OIDC token for the dispatcher
    uses: entur/gha-workflow-dispatch/.github/workflows/dispatch.yml@f9c34ffe71ac333ff70409e7be41bf7fe94fdaa6 # v1.0.0
    with:
      workflow_type: build # Must match the allowlist key and the repository_dispatch type in the internal repo
      target_repository: entur/oss-demo-app-internal # The internal repo that receives the dispatch
```

</details>

Do not merge the branch yet, as the internal repo is not ready to receive the dispatch. You will do that after the next task.

### Task 2: (internal) Add the allowlist and the receiving workflow

The internal repo needs two things:
1. The allowlist that says which public repo and workflow may dispatch to the internal repo.
2. A workflow that receives the dispatch. It can be any workflow you want to trigger downstream. Here it fetches the image from the public run, pushes it, and deploys it to a GKE cluster.

Both files are read from the **default branch** only, so they must be merged to `main` before a dispatch works. A new allowlist can take a few minutes to be visible to the dispatcher. If the first dispatch fails with `allowlist_not_found`, re-run the failed job once.

The allowlist is a YAML file with this structure:

- `version`: set to `1`
- `workflow_type`: a map with one key per workflow type. The key is sent as the `repository_dispatch` event type, so it must match both `workflow_type` in the public repo's `cd.yml` and `repository_dispatch: types:` in the receiving workflow
- `sources` under each type: a list of entries, each with
  - `repository`: the public repo that is allowed to dispatch
  - `workflow`: the calling workflow file in the public repo
  - `events`: the workflow events that may trigger the dispatch

Checklist:

- [ ] Create a new branch from main in `entur/oss-demo-app-internal`, e.g. `add-receiving-workflow`
- [ ] Add `.github/dispatch_allowlist.yaml` that lets `entur/oss-demo-app` dispatch the type you chose in Task 1, from `.github/workflows/cd.yml`, on a `push` to `main`

<details>
<summary>Solution: <code>.github/dispatch_allowlist.yaml</code></summary>

```yaml
version: 1
workflow_type:
  build:
    sources:
      - repository: entur/oss-demo-app
        workflow: .github/workflows/cd.yml
        events: [push]
        refs: [refs/heads/main]
```

</details>

- [ ] Add a workflow `.github/workflows/cd.yml` that runs on `repository_dispatch` with the same type. It should have these jobs:
  - **fetch the image:** download the artifact `oss-demo-app` from the public run, then upload it again in this run, so the push job can find it. The public repo and run id are in `github.event.client_payload` (set by the dispatcher). The download needs the `GITHUB_TOKEN`
  - **lint the Helm chart** `helm/oss-demo-app` for `dev`, with the values file `values-kub-ent-dev.yaml`
  - **push the image** with the shared `entur/gha-docker` `push.yml@v1`, image name `oss-demo-app`, after the image is fetched
  - **deploy** with the shared `entur/gha-helm` `deploy.yml@v1` to `dev`, after lint and push. Chart `helm/oss-demo-app`, release and namespace `oss-demo-app`, and the image name and tag from the outputs of the push job. Only one deploy to `dev` should run at a time

  The push and deploy jobs need the repository's secrets, so pass them on with `secrets: inherit`. Look at the inputs of each reusable workflow in its own repository if you are unsure what to set.

<details>
<summary>Solution: <code>.github/workflows/cd.yml</code></summary>

```yaml
name: CD

on:
  repository_dispatch:
    types: [build] # Must match workflow_type in the public repo's cd.yml

jobs:
  fetch-image:
    runs-on: ubuntu-24.04
    env:
      REPOSITORY: ${{ github.event.client_payload.repository }}
      RUN_ID: ${{ github.event.client_payload.run_id }}
    steps:
      - uses: actions/download-artifact@v8
        with:
          name: oss-demo-app # The image artifact is named after image_name
          github-token: ${{ secrets.GITHUB_TOKEN }}
          repository: ${{ env.REPOSITORY }}
          run-id: ${{ env.RUN_ID }}
          path: /tmp
      - uses: actions/upload-artifact@v7
        with:
          name: oss-demo-app
          path: /tmp/oss-demo-app.tar
          retention-days: 4

  helm-lint:
    uses: entur/gha-helm/.github/workflows/lint.yml@v1
    with:
      chart: helm/oss-demo-app
      environment: dev
      values: values-kub-ent-dev.yaml

  docker-push:
    needs: [fetch-image]
    uses: entur/gha-docker/.github/workflows/push.yml@v1
    with:
      image_name: oss-demo-app
    secrets: inherit

  helm-deploy:
    needs: [helm-lint, docker-push]
    uses: entur/gha-helm/.github/workflows/deploy.yml@v1
    concurrency:
      group: cd-deploy-dev
      cancel-in-progress: false
    with:
      environment: dev
      chart: helm/oss-demo-app
      release_name: oss-demo-app
      namespace: oss-demo-app
      image: ${{ needs.docker-push.outputs.image_name }}:${{ needs.docker-push.outputs.image_tag }}
    secrets: inherit
```

</details>

- [ ] Open a PR and merge it to `main` after the checks are green. The workflow only runs on a dispatch, so it will not show up in the PR checks

### Task 3: (public) Merge and watch it deploy

- [ ] Merge the public branch from Task 1 to `main`
- [ ] Follow the `CD` run in this repo: `docker-build`, then `trigger-downstream-cd`
- [ ] Follow the `CD` run in `entur/oss-demo-app-internal`: `fetch-image`, `docker-push`, `helm-deploy`
- [ ] Verify the app is running and healthy in the `oss-demo-app` namespace in the dev cluster

If you now have an app running in the dev cluster, congratulations! You have successfully connected a public repo to an internal repo through the OSS dispatcher, and deployed an image built in the public repo to a GKE cluster.

If not, attempt to debug the problem. Let us know if you are stuck or need help.

### Task 4: (Optional) Deploy on a pull request

Tasks 1-3 are the main exercise. Tasks 4 and 5 test your understanding of the flow. Note down what makes sense or what is confusing.

**Goal:** a pull request in the public repo deploys its image to `dev`, in addition to a merge to `main`.

Checklist:

- [ ] Create a branch in each repo. Change the public `cd.yml` and the internal allowlist so that a pull request dispatches
- [ ] Merge the internal change first, then open a pull request in the public repo
- [ ] Check that the `CD` run in the internal repo starts for the pull request, and that the app is deployed
- [ ] Which `ref` and `event` does the internal run see? Where do they come from?

<details>
<summary>Hints</summary>

- Start with the dispatch request being rejected. What does the OIDC token say about the event and the ref on a pull request? See GitHub's documentation for `GITHUB_REF` on the `pull_request` event.
- `refs` applies to a whole allowlist entry. Can you keep `main` locked down for pushes while giving pull requests their own rules? An allowlist can have more than one entry per workflow type.
- The relay sets `repository`, `ref` and `run_id` from the OIDC token. They are in `github.event.client_payload` in the receiving workflow.

</details>

Merge the allowlist change before the public change, otherwise the first dispatch is rejected.

### Task 5: (Optional) Send a custom payload

**Goal:** show who deployed, and a short note on why, on the summary page of the internal `CD` run.

The dispatch job has an optional `payload` input. It must be a JSON object, and it arrives in the internal workflow as `github.event.client_payload.custom_payload`. The relay does not change it, so it is input from the sender and should be treated as untrusted. Values that the relay sets itself from the OIDC token (`repository`, `ref`, `run_id`) are not part of it.

Checklist:

- [ ] Send a payload from the public repo with the two values
- [ ] Read them in the internal repo and write them to the run's summary page (`$GITHUB_STEP_SUMMARY`)
- [ ] Which values in your summary come from the payload, and which are set by the dispatcher? Which can you trust?

### Deployment flow

1. A merge to `main` runs `cd.yml` in this repo, which builds the image as an artifact.
2. The `trigger-downstream-cd` job asks the OSS Dispatcher to send a `build` event to `entur/oss-demo-app-internal`, with an OIDC token that proves which repo and workflow is calling.
3. The dispatcher checks the request against `.github/dispatch_allowlist.yaml` on the internal repo's default branch, then sends a `repository_dispatch` event.
4. The internal `cd.yml` downloads the image artifact from the public run, pushes it to the container registry (GCR) and deploys it with Helm.

## Licence

EUPL v1.2, see [LICENCE.md](LICENCE.md).
