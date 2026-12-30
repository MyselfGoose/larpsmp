---
paths:
  - "web/**"
---
Next.js app (React, `pg`, `zod`). Validate all request input with zod; parameterised SQL only; the public site reads the public read model (V019/V020), never auth tables. Keep secrets in `web/.env.local` (never read it). Verify UI changes with `npm run typecheck && npm run lint && npm test`, then in the browser via Playwright at 375/768/1280 widths.
