---
name: proctorlab-ui
description: How the ProctorLab web app and Secure Client UI is built — the shared @proctorlab/ui package (theme tokens, shadcn/ui components, logo, exam screens), light and dark theming, the app shell, the typed API hooks, copy conventions, and how to check UI work with screenshots in both themes. Use for any change to apps/web, apps/exam-client's renderer or packages/ui, together with the frontend-design skill for visual direction.
---

# ProctorLab UI

## Where the UI lives

| Path | What |
|---|---|
| `packages/ui/src/theme.css` | The design tokens (CSS variables on `:root` and `.dark`, OKLCH), fonts, Tailwind v4 `@theme` mapping. Both apps import it |
| `packages/ui/src/components/` | shadcn/ui components (Radix + Tailwind). Add one: `npx shadcn@latest add <name> --cwd packages/ui`, import as `@proctorlab/ui/components/<name>` |
| `packages/ui/src/exam/` | Screens shared by the web app and the Secure Client: `ExamRunner`, `QuestionField`, `CodingWorkspace` |
| `packages/ui/src/brand/Logo.tsx`, `assets/` | The logo (light and dark variants) |
| `packages/ui/src/lib/` | `cn()`, formatting, colour-scheme handling |
| `apps/web/src/app/Layout.tsx`, `App.tsx` | The web app shell and routes (react-router 7); role guards in `app/roles.tsx` |
| `apps/web/src/pages/`, `components/` | Pages and their parts, grouped by domain (exam, session, monitor, environment, attempt) |
| `apps/web/src/api/queries.ts`, `packages/api-client` | TanStack Query hooks over the typed client generated from OpenAPI |
| `apps/exam-client/src/renderer/` | The Secure Client's window (Electron); it has no network access of its own: API calls go through `window.proctorlab` |

## Rules that keep it coherent

- **Tokens, never literal colours.** Use `bg-background`, `text-muted-foreground`, `border-border`, `bg-primary`, `text-destructive`,
  `text-success`, the `sidebar-*` tokens… Every token has a light and a dark value in `theme.css`; a new colour is added there, in both.
  Check contrast in both themes (body text ≥ 4.5:1).
- **Dark mode** is the `.dark` class on `<html>`. Changing how it is chosen is done in `packages/ui/src/lib/color-scheme.ts`, for both apps.
- **One component library.** Extend the shared components (variants with `cva`) rather than restyling them page by page. Shared between
  the web app and the Secure Client means it goes in `packages/ui`.
- **Data comes from the hooks** in `api/queries.ts` (and `@proctorlab/api-client`); loading → skeleton, error → `ProblemMessage`, empty →
  a sentence that says what to do next. Mutations invalidate the queries they change and confirm with a `sonner` toast.
- **Destructive actions** (delete an exam, end an attempt) go through an `AlertDialog` that names the object and the consequence.
- **Accessibility.** Every control is reachable and visible with the keyboard; icon-only buttons have `aria-label`; dialogs trap focus
  (Radix does); motion respects `prefers-reduced-motion`. Tests and e2e scripts find elements by role, label and `data-*` attributes
  (`data-seat`, `data-alert`, `data-check`, `data-testid=ide-frame`…): keep them when restyling.
- **Copy.** Plain verbs, sentence case, the user's words (a candidate, a session, the exam), no apology in errors and no filler.
  A button says what happens ("Delete exam"), and the toast says it happened ("Exam deleted").

## Checking UI work

```bash
npm run build:web                                   # type-check and build
npm run dev:web                                     # hot reload on :5173 against the running API (or rebuild the web container)
node .claude/skills/proctorlab-ui/scripts/screens.mjs /tmp/shots teacher1 / /exams /environments
node .claude/skills/proctorlab-ui/scripts/screens.mjs /tmp/shots student1 /
```

The script signs in, then saves every page in light and dark at 1440 px and 390 px, and prints page errors. Read the screenshots and
fix what looks wrong before reporting; check the Secure Client's screens too when `packages/ui` changed (proctorlab-verify skill).
