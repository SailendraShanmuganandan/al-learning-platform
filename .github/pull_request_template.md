## Summary

<!-- What does this change and why? -->

## Checklist

- [ ] CI is green (backend `mvnw verify`, frontend type check + build, Docker build, compose smoke test)
- [ ] Schema changed? Added a **new** Flyway migration (`V<next>__description.sql`). Never edit an already-applied migration
- [ ] No secrets, `.env` files or real credentials committed (`bash scripts/check-secrets.sh` passes)
- [ ] Config changed? Updated `.env.example` and `docs/DEPLOYMENT.md`
