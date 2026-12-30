# Model usage audit

Last verified: 2026-12-24 (ids, prices and shutdown dates)

Every place this application calls a model, what it is used for, and where the
model name is set. Model ids were checked against `GET /v1/models` on the
production OpenAI account, and prices against developers.openai.com/api/docs/pricing,
on 2026-12-24.

## Inventory

| # | Purpose | Model | Set in | Provider path |
| --- | --- | --- | --- | --- |
| 1 | Portfolio chatbot (tool-enabled, streaming) | `gpt-6-luna` | `spring.ai.openai.chat.model`, env `OPENAI_CHAT_MODEL`; `reasoning_effort: none` from `ChatConfig.chatOptions()` | Spring AI `openai`, client default options |
| 2 | Chat topic guardrail — classifies whether an incoming question is on-topic before it reaches the main chat | `gpt-6-luna` | hardcoded, `chat/GuardrailAdvisor.java`; `reasoning_effort: low` | Spring AI `openai`, per-call options |
| 3 | Content aggregation classifier — article vs event, 2-3 sentence summary, event date/venue/location, published date | `gpt-6-luna` | `ContentAggregationAgent.CLASSIFIER_MODEL` | Embabel `Ai.withLlm` |
| 4 | Weekly digest body and metadata | `gpt-6-luna` | `aggregation.digest.model`, env `DIGEST_MODEL` | Embabel `Ai.withLlm` |
| 5 | Article summaries (on demand and on favourite) | `gpt-6-luna` | `aggregation.summary.model`, env `ARTICLE_SUMMARY_MODEL` | Embabel `Ai.withLlm` |
| 6 | `/status` release notes | `gpt-6-luna` | `platform.releases.summaries.model`, env `PLATFORM_RELEASE_SUMMARY_MODEL` | Embabel `Ai.withLlm` |
| 7 | Term Time chat (tool-driven) | `gpt-6-luna` | `school.chat-model`, env `SCHOOL_CHAT_MODEL`; `reasoning_effort: none` per call | Spring AI `openai`, per-call options |
| 8 | Term Time guardrail and event extraction | `gpt-6-luna` | `school.guardrail-model`, env `SCHOOL_GUARDRAIL_MODEL` | Spring AI / Embabel |
| 9 | Term Time photographed-note transcription (vision) | `gpt-6-luna` | `school.vision-model`, env `SCHOOL_VISION_MODEL` | Embabel `Ai.withLlm` |
| 10 | CoParent Quick add and statement suggestions | `gpt-6-luna` | `coparent.assistant.model` / `coparent.statements.model`; `reasoning_effort: none` per call | Spring AI `openai`, per-call options |
| 11 | Retrospective digest metadata fix — Mongock change unit `V006FixAiBlogTitles` | `gpt-4o-mini` | hardcoded, already applied | Embabel `Ai.withLlm`, pinned model overload |
| 12 | Embeddings for RAG retrieval (chat context) and site search | `text-embedding-3-small` | `spring.ai.openai.embedding.model` | Spring AI `openai` |
| 13 | Featured image generation — digests, and aggregated articles with no `og:image` | `gpt-image-2.6-sunburst` | hardcoded, `media/BlogImageGenerationService.IMAGE_MODEL` (the yaml value only documents it) | Spring AI `openai` |
| 14 | Langfuse LLM-as-a-judge evaluators scoring chat traces | `gpt-6-luna` | `JUDGE_MODEL` env, default in `scripts/bootstrap-langfuse-evaluators.sh` | Langfuse, outside the app |
| 15 | Software Factory: code review, feedback, deploy triage | Claude `sonnet` / `haiku` | `CLAUDE_MODEL`, `FACTORY_*_MODEL` env | Claude Code binary |
| 16 | Meals: quick add and recipe reading (text and photos) | `gpt-5.6-luna` | `meals.model`, env `MEALS_MODEL` | Spring AI `openai`, per-call options |
| 17 | Meals: a photo for a recipe without one | `gpt-image-2.6-sunburst` | hardcoded, `meals/MealPhotoGenerator.IMAGE_MODEL` | Spring AI `openai` |
| 18 | Dashboard article themes | `gpt-6-luna` | `dashboard.themes.model`, env `DASHBOARD_THEMES_MODEL` | Embabel `Ai.withLlm` |
| 19 | The children's game: photographed word lists, example sentences, checking stories | `gpt-6-luna` | `brainwave.model`, env `BRAINWAVE_MODEL` | Spring AI `openai`, per-call options |
| 20 | The children's game: writing a new story and its questions, at most three a day, about $0.03 each | `gpt-6.1-terra` | `brainwave.story-model`, env `BRAINWAVE_STORY_MODEL` | Spring AI `openai`, per-call options |

### The GPT-6 move (2026-10-17)

`gpt-6-luna` costs $0.10/$0.50 per 1M tokens against `gpt-5.6-luna`'s $0.20/$1.20
and `gpt-5.4-nano`'s $0.20/$1.25. Measured on a real 8,000-character article summary:
11.9s and $0.00075 against gpt-5.6-luna's 11.0s and $0.00161. It accepts the same
request shapes as gpt-5.6-luna (verified live): no `temperature` other than 1,
`max_completion_tokens` not `max_tokens`, `response_format: json_schema`, images in, and
function tools **only with `reasoning_effort: none`**. Unlike gpt-5.6-luna it reasons by
default (about 280 reasoning tokens on that summary), which is why the portfolio chat,
the one caller that sent tools with no effort at all, needed `ChatConfig.chatOptions()`.

Deliberately not moved:

- **Row 12.** OpenAI has no newer embedding model, and changing it re-embeds everything.

### The guardrail's model (2026-12-24)

Row 2 left `gpt-4o-mini` ahead of its shutdown. The real prompt was run over 73 labelled questions,
48 to let through and 25 to block, three times each except for `gpt-4o-mini` (once):

| Model | Effort | Wrong | Median | p95 |
| --- | --- | --- | --- | --- |
| `gpt-4o-mini` | n/a | 9 of 73, all good questions blocked | 0.86s | 1.13s |
| `gpt-6-luna` | none | 1 of 219, a prompt-extraction attempt let through | 0.76s | 1.12s |
| **`gpt-6-luna`** | **low** | **0 of 219** | **0.86s** | **1.37s** |
| `gpt-6-luna` | default | 1 of 219, a good question blocked | 0.90s | 1.43s |
| `gpt-6.1-terra` | none | 0 of 219, at about 8 times the price | 1.16s | 1.51s |

### Newer models looked at (2026-12-24)

Per 1M tokens, in/out: `gpt-6-luna` $0.10/$0.50, `gpt-6.1-terra` $1/$5, `gpt-6.2-sol` $2/$10,
`gpt-6.3-astra` $8/$40. There is no newer luna and no newer embedding model. Small samples:

- **Article summaries** (three articles): `gpt-6-luna` followed the prompt better than
  `gpt-5.6-luna` at about half the price. Terra and Sol wrote slightly better at 8 and 17 times it.
- **Portfolio chat** (six questions with the live tools): `gpt-6-luna` took 3-8s, terra 4-10s at 5
  to 16 times the price and no clear gain. `gpt-6.2-sol` does not accept `reasoning_effort: none`,
  so it cannot be used with tools on Chat Completions.
- **Images** (one prompt, medium, 1536x1024): `gpt-image-2` 34.7s and $0.042,
  `gpt-image-2.6-flare` 8.9s and $0.035, `gpt-image-2.6-sunburst` 42.5s and $0.035. Flare looks
  more like an infographic, the other two more like a photograph. Simon chose Sunburst for its look;
  the wait does not matter. A meal photo has not been tried on it yet.

### Retirements

OpenAI publishes shutdown dates at developers.openai.com/api/docs/deprecations. Read 2026-12-24:

| Model | Shut down | Used by |
| --- | --- | --- |
| `gpt-5-nano` | 2026-12-11 | Row 8, until it moved to `gpt-6-luna` |
| `gpt-4o-mini` | 2027-01-14 | Rows 2 and 14, until they moved to `gpt-6-luna` |
| `gpt-image-2` | 2027-02-10 | Rows 13 and 17, until they moved to `gpt-image-2.6-sunburst` |

**A retired model fails quietly here.** Row 8 answered 404 from the day it was shut down: the topic
gate lets a question through when its check fails, and event extraction logs a WARN and finds no
dates. Embabel had also dropped it from its registry. Row 2 lets questions through in the same way.

**So does an account with no credit.** On 2026-12-24 every call began answering
`429 You have no credits remaining`: chat, summaries and vector search all stop, and only the logs
say why.

**Evaluators already in Langfuse keep the model they were created with.** Run
`scripts/bootstrap-langfuse-evaluators.sh` again to move them.

**A model named in the environment beats every default here.** The shared env file pinned
`ARTICLE_SUMMARY_MODEL=gpt-5.6-luna` from before 2026-10-17 until 2026-12-24. Wherever a `.env` sets one of the
variables above, the default does nothing until that line is changed or removed.

Web search (`websearch/SearxngClient.java`) hits a self-hosted SearxNG
instance and involves no model. Web fetch (`webfetch/UrlFetcher.java`) and the
content scrapers (`agents/scrapers/`) are plain HTTP plus Jsoup.

## Things worth knowing

**One Spring AI OpenAI module since the Boot 4 upgrade.** Spring AI 2.0 folded the old
`openai-sdk` module into `spring-ai-openai`, which drives chat, embeddings and images
through the official openai-java SDK. The two-prefix arrangement this section used to
describe is gone (see the comment above `spring.ai.openai` in `application.yml`).

**Do not add `reasoning-effort` to the shared chat defaults.** Spring AI merges
those defaults into every per-call `OpenAiChatOptions`, and each caller needs its own: `none`
with tools, `low` for the guardrail.
The callers that need `reasoning_effort: none` (rows 1, 7 and 10: tools on a luna model)
set it on their own client or call. `ChatRequestOptionsWireTest` reads the portfolio
chat's and the guardrail's request bodies off the wire to keep the two apart.

**Embabel carries its own model registry.** `embabel-agent-openai` bundles
`classpath:models/openai-models.yml` and registers one Spring bean per entry, and
`Ai.withLlm(...)` resolves against those beans. So rows 3-6 and 18 can only name a model that file
lists; being valid at OpenAI is not enough. Embabel 1.5.6 lists every model we use, so the two
registrations we used to make by hand are gone. If a new model is missing, register it with
`OpenAiCompatibleModelFactory`, and delete that once Embabel lists it: a model registered twice
uses whichever comes first.

**Embabel puts the GPT-6 and GPT-5.6 models on the Responses endpoint.** `application.yml` puts
both lunas back on Chat Completions with `api-format-overrides`, because none of our Embabel
calls has tools. `EmbabelModelsTest` checks each model is there once and which endpoint it calls.

**`gpt-5.6` is an alias for Sol, not Luna.** Naming the family without the
suffix silently selects a different, more expensive model. Always use the full
id.

**Most GPT-5.x models reject `temperature`.** Only the default value of 1 is
accepted; anything else is a 400, and gpt-6-luna is no exception. On row 2 that would leave the
topic gate open, so `ChatRequestOptionsWireTest` checks that it sends none.

**The image model is set in two places.** `spring.ai.openai.image.model` and the
`IMAGE_MODEL` constant in `media/BlogImageGenerationService.java` both say
`gpt-image-2.6-sunburst`; the constant is what the call actually uses. Changing only the
yaml will appear to work and change nothing.

**Row 2 is the only guardrail.** If its classification call fails, the advisor
returns null and the request proceeds to the main chat ungated — a model
change here is a security-relevant change, not just a cost one.

## Framework versions

Spring Boot 4.2.1, Spring AI 2.1.1 and Embabel 1.5.6 since December 2026. The three move together:
Embabel and Spring AI each declare the Boot line they need. See
[runbooks/spring-boot-4-2-upgrade.md](runbooks/spring-boot-4-2-upgrade.md).

## When adding or changing a model

1. Confirm the id exists on the account: `GET /v1/models`.
2. If it is an Embabel call site (rows 3-6 and 18), confirm the model is registered —
   see "Embabel carries its own model registry" — before assuming the name resolves.
3. Check parameter support. The whole GPT-5.4 family sets
   `supports_temperature: false` in Embabel's registry; newer families may
   differ, and unsupported parameters surface as 400s or, worse, as silently
   dropped behaviour.
4. Update this table.
