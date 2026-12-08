# Skills de Claude Code para Athoox

Skills de terceros copiadas sin cambios desde sus repositorios originales (revisadas el 2026-11-29:
SKILL.md, referencias y scripts leídos; ningún script hace llamadas de red ni borra archivos).
Claude Code las carga solo cuando la tarea encaja con su descripción.

| Skill | Origen | Commit | Licencia |
|---|---|---|---|
| anr-audit-and-fix | [android/skills](https://github.com/android/skills) (Google) | 7f7b217 | Apache-2.0 |
| jetpack-compose-performance | android/skills (Google) | 7f7b217 | Apache-2.0 |
| r8-analyzer | android/skills (Google) | 7f7b217 | Apache-2.0 |
| android-permissions-security | android/skills (Google) | 7f7b217 | Apache-2.0 |
| android-intent-security | android/skills (Google) | 7f7b217 | Apache-2.0 |
| compose-performance | [chrisbanes/skills](https://github.com/chrisbanes/skills) | 47a65a2 | Apache-2.0 |
| compose-state-and-effects | chrisbanes/skills | 47a65a2 | Apache-2.0 |
| kotlin-concurrency-and-flow | chrisbanes/skills | 47a65a2 | Apache-2.0 |
| compose-animations | chrisbanes/skills | 47a65a2 | Apache-2.0 |
| android-source-search | [rcosteira79/android-skills](https://github.com/rcosteira79/android-skills) | fa39ae2 | MIT |
| android-debugging | rcosteira79/android-skills | fa39ae2 | MIT |
| impeccable (+ `.claude/agents/impeccable-*.md`) | [pbakaus/impeccable](https://github.com/pbakaus/impeccable) v4.12.1 | e133001 | Apache-2.0 |

## Notas para este proyecto

- Las skills de chrisbanes enlazan a `gradle-run` (un envoltorio de Gradle) y a otras skills suyas
  que no se han copiado. Aquí Gradle se lanza de forma normal (`./gradlew`), según el README del proyecto.
- Athoox no usa base de datos, Hilt ni Retrofit: si una skill sugiere introducirlos, ignorarlo.
- La radio ejecuta API 29 (Android 10); las recomendaciones de APIs más nuevas deben comprobar `minSdk`.
- **Impeccable** (añadida el 2026-11-30) da vocabulario y revisiones de diseño: `/impeccable critique`,
  `audit`, `typeset`, `polish`, `document`… Lee `DESIGN.md` y `PRODUCT.md` de la raíz. Su modo Live, el
  detector automático y el hook son solo para webs: el hook está desactivado en `.impeccable/config.json`.
  A diferencia de las demás, su lanzador (`scripts/impeccable`) descarga una vez un binario desde las
  releases de GitHub del autor (se guarda en `scripts/bin/`, ignorado por Git). Para revisar pantallas,
  usar capturas Paparazzi temporales (ver `docs/diseno/`).
- Para actualizar una skill, volver a copiar su carpeta desde el repositorio original y actualizar el commit de esta tabla.
- **bmw-ui** (añadida el 2026-12-03) es propia del proyecto, no una copia: reglas del estilo visual
  «iDrive limpio» (Ajustes › Estilo visual) adaptadas a Compose. La skill comunitaria `bmw-design`
  (anubhavg-icpl/vibe, CC-BY-NC-SA-4.0) solo se leyó como referencia: describe la web bmw.com, no un HMI.
