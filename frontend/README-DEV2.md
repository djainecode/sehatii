# Developer 2: the patient side (built)

Screens: SHR-01, SHR-02, SHR-03, GST-01, PAT-01, SHR-04, PAT-02, PAT-03, GST-02, SHR-10.
Components: CMP-04 slot picker, CMP-05 doctor card, CMP-06 status badge, CMP-07 confirm sheet, CMP-08 pager/list
(in `src/shared/ui`), the appointment summary and policy text (W-26, W-19) in `src/features/appointments/components`.

## Entry, routes and session (one of each)
- `src/main.tsx` is the only entry; `src/app/router.tsx` holds every route and the role guards (403 page for the wrong role).
- `src/app/session.tsx` is the only session source: the `['me']` query. After a login, a logout or a registration
  verify, call `queryClient.invalidateQueries({ queryKey: ME_KEY })`. Read it with `useSession()`.
- The shell is the lead's `src/shared/ui/AppShell` (CMP-01).

## Stand-ins for the lead's work (replace when the real ones land)
- `src/shared/ui/OtpStep.tsx` (CMP-03), `src/shared/ui/formErrors.ts` (CMP-11), `src/shared/ui/SystemPages.tsx` (SHR-12)
- the link-invalid page in the GST-02 gate (SHR-09)

## Run
    npm install
    npx openapi-typescript ../docs/03-api/openapi.yaml -o src/shared/api/schema.d.ts
    npx @stoplight/prism-cli@5.14.2 mock ../docs/03-api/openapi.yaml -p 4010
    npm run dev:all      # starts the mock server (port 4010) and the app together
    # or two terminals: `npm run mock` and `npm run dev` (API_TARGET=real for the backend)
    npm run typecheck && npm run lint && npm test && npm run build
