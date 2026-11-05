# Sehatii

Sehatii is a web platform where patients in Algeria find private practitioners and book a consultation in person, by video or at home.

This repository holds the code.

| Folder | What it holds | Who works in it |
|---|---|---|
| `backend/` | The Spring Boot modular monolith (Java 21, Maven), with its Flyway migrations and tests | Djaine |
| `frontend/` | The React and TypeScript app (Vite, Mantine) | The frontend team |
| `search-assistant/` | The search assistant service | The assistant's developer |
| `docs/03-api/` | The API contract, `openapi.yaml`. The backend implements it and the frontend generates its types and runs its mock from it | Read by everyone, changed only by Djaine |

The `backend/`, `frontend/` and `search-assistant/` folders appear with their first pull request. Each one gets its own README explaining how to run it.

## Rules

- **`main` is protected.** Every change arrives through a pull request, and a pull request merges only when CI passes.
- **Branches** are short-lived and named `feature/<n>-<name>`, where `<n>` is the board issue's number.
- **Pull requests** are squash-merged. Frontend pull requests are reviewed by the frontend lead, and the lead's own by another frontend developer.
- **`docs/03-api/openapi.yaml`** is generated. Never edit it by hand. If something in it looks wrong, tell Djaine.
- **Never commit** secrets, `.env` files with real values, keys, or real people's data.

## The contract

`docs/03-api/openapi.yaml` is version 1.1 of the API contract. When it changes, the new version replaces this file in its own pull request, and the frontend regenerates its types.
