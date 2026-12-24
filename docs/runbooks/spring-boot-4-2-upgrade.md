# Spring Boot 4.2 and Spring AI 2.1 upgrade

December 2026. The upgrade before it, from Boot 3.5, is in
[spring-boot-4-upgrade.md](spring-boot-4-upgrade.md), and most of what it says about traps still
holds.

| | Before | After |
| --- | --- | --- |
| Spring Boot | 4.1.1 | 4.2.1 |
| Spring AI | 2.0.1 | 2.1.1 |
| Embabel | 1.5.1 | 1.5.6 |
| OpenTelemetry instrumentation | 2.33.0 | 2.34.0 |
| Elasticsearch (client and server) | 9.4.5 | 9.5.7 |

Java 25, Gradle 9.7.1, Mongock 5.5.1, Temporal 1.36.0 and Testcontainers 2.0.5 did not change.

Spring Boot, Spring AI and Embabel move together, because Spring AI and Embabel each declare the
Boot line they are built for. Boot manages the Elasticsearch client, so its version decides the
server's.

## Deploying it

The new images work with the old Elasticsearch: the 9.5.7 client passed every Elasticsearch test
here against a 9.4.5 server. So the order below never leaves the site without search, and there is
no rush between the steps.

`elasticsearch` is not in `FACTORY_DEPLOY_RECREATABLE`, so the first deploy ships the images and
holds the configuration back. **Every deploy after it does the same until step 3 is done.**

1. Take a full application backup (the `prod-backup-ops` skill) and check that it holds the vector
   indices. The search indices rebuild from MongoDB; the vectors cost embedding calls to make again.
2. Merge. Let the deploy finish, then check the site, both chats and Loki for `SIGILL` (see
   [build-and-startup.md](build-and-startup.md), "Class data only"). An Apple Silicon Mac does not
   reproduce that crash, so the Pi is the first real test of the new image's AOT cache.
3. Recreate Elasticsearch by hand, using the command the deploy report prints. This is one-way:
   9.4.5 will not start again on a data directory 9.5.7 has opened. Going back means restoring the
   backup from step 1 into an empty volume.
4. Recreate the deployer by hand, as after any change to `software-factory/`:
   `docker compose -f docker-compose.prod.yml up -d --no-deps deployer`.

## The backend image

Boot 4.2 changed two things about `bootBuildImage` that only show when the container runs.
`backend/build.gradle.kts` sets both.

- **The builder is pinned.** The new default is a later Ubuntu whose run image has no shell. The
  backend's Docker healthcheck runs in one, so the container would never be healthy.
- **`BP_SPRING_CLOUD_BINDINGS_DISABLED` is on.** The buildpack still adds `spring-cloud-bindings`,
  and Boot 4.2 refuses to start with it.

## Version pins that went away

The root `build.gradle.kts` pinned OpenTelemetry, Tomcat and both Jackson lines above Boot 4.1.1 to
clear CVEs. Boot 4.2.1 ships at or above all four, so the pins would now hold those libraries back.
The comment in that file says how to add the next one. The four `constraints` in
`backend/build.gradle.kts` still raise what they name, and stay.

## Chat memory is now Spring AI sessions

Both chats used `MessageWindowChatMemory` with a filter that removed tool calls. They now use the
session advisors from Spring AI 2.1.

**What is remembered** is one rule for both chats, `ConversationMemory`: the last ten questions and
answers, and the tool calls and results of the newest turn only. So a follow-up such as "which of
those is on a Saturday?" can be answered from what was just looked up. Everything kept is sent again
with each later question, which is why older tool results go.

**How it is held** is `BoundedSessionService`, one per chat, in memory. A restart forgets every
conversation, as before. It limits three things the library does not:

- the number of sessions (500, `chat.session.max-sessions` and `school.chat.memory.max-sessions`);
- how long an idle one lives (30 minutes);
- compacted messages, which the library marks and keeps, and this deletes.

**The order of the advisors matters**, and `ChatConversationWireTest` pins it by reading the
requests a stub OpenAI server receives over several turns:

| Order | Advisor | Why there |
| --- | --- | --- |
| `HIGHEST_PRECEDENCE + 100` | `GuardrailAdvisor` | Outside everything: a declined question is never remembered, and is classified once |
| `+ 200` | Session turn | Opens the turn |
| `+ 300` | Tool loop | Everything after this runs once per round of tools |
| `+ 1000` | Session memory | Adds the history |
| `100` | `ContextAwareQuestionAnswerAdvisor` | Innermost, so it can read the history |

Left at its old order of 0, the guardrail would sit inside the tool loop and pay for a classifier
call on every round.

The guardrail's classifier is a blocking call. It now runs on its own scheduler rather than on the
thread handling the visitor's WebSocket message, and takes the tracing context with it.

## Tool calls are counted by wrapping

`ChatConfig` used to build its own `ToolCallingManager`, copied from Spring AI's auto-configuration.
2.1 added per-turn limits and a confirmation policy to that bean, which a copy would have left out
without an error. `ToolCallCountingPostProcessor` wraps the auto-configured one instead.

## Embabel's models

Embabel 1.5.6 changed which OpenAI models it registers.

- **It now registers `gpt-6-luna` and `gpt-5.6-luna` itself**, so our own beans for them in
  `AgentConfig` were duplicates, and that class is deleted.
- **It puts both on OpenAI's Responses endpoint.** `embabel.agent.platform.models.openai
  .api-format-overrides` in `application.yml` keeps them on chat completions, where every prompt here
  was tested.
- **It dropped `gpt-5-nano`**, because OpenAI shut that model down on 2026-12-11.

`EmbabelModelsTest` runs Embabel's real auto-configuration under the shipped `application.yml`. The
rest of the suite leaves that auto-configuration out, so nothing else would notice.

### Term Time was using the model that was shut down

`gpt-5-nano` was Term Time's guardrail and its date extractor (`SCHOOL_GUARDRAIL_MODEL`). From
2026-12-11 both calls answered 404 and neither stopped anything: the guardrail lets a question
through when it fails, and an email whose extraction fails is stored without its dates. The default
is now `gpt-6-luna`.

**Check after deploying:** no `Event extraction failed` lines for `backend` in Loki. If `.env` on the
host sets `SCHOOL_GUARDRAIL_MODEL`, it wins over the new default and must be changed too.

**Documents stored in between are not read again by themselves**, because an unchanged email is
skipped. The `Event extraction failed` lines name them. Correcting a document's text or year groups
at `/admin/school/documents` reads its dates again. Deleting and re-syncing, as
[term-time.md](term-time.md) describes for a backfill, also works but loses the approval decisions.

## Checks to repeat next time

- **Check every model id against OpenAI's deprecations page.** `docs/model-usage.md` lists the ids and
  the shutdown dates known in December 2026.

- **Run the backend tests with two to four Gradle workers on a Mac.** With more, Elasticsearch
  containers fail to start for lack of memory, which reads like a version problem.
- **Read the Mongock output.** `application-test.yml` turns Mongock off, so look for `APPLIED` lines
  from `V011SeedAndBackfillDanVegaBlogIntegrationTest`.
- **Build the backend image and start it.** Neither image setting above is covered by a test.
- **Run Elasticsearch's new version on a copy of an existing data directory**, not only an empty one.
