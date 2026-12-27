# AI

## How a risk level is reached

1. **Normalise**: digits, accents, Arabic letter variants, look-alike and invisible characters. Screenshots are read locally with Tesseract, small ones after being enlarged; voice notes need a speech model.
2. **Rules** find concepts (a code, a card, urgency, a fee…) in Darija, Arabizi, French, Arabic and English, then combinations of them. Each gives a weighted signal with the words that triggered it. A long text, such as a page in a screenshot, is judged by its most suspicious passage of 45 words, and a password or code there only counts when the same sentence asks for it.
3. **fiQ's own model** ([`PatternModel`](../backend/submission/src/main/java/ma/fiq/submission/service/analysis/PatternModel.java)) judges how the whole message is written: words, pairs, letter groups, spelling-free Darija, and the moves a scam makes. It is a small file inside the service: no network, no key, a fraction of a millisecond.
4. **Library of known scams**: [86 families written by us](../backend/common/src/main/resources/library/scams.txt), expanded into 16,900 variants and stored in the database with their embeddings at startup. A near copy (similarity from 0.81) is a reason of its own (`KNOWN_SCAM`). From 0.74 fiQ names the family a message resembles; below that the closest family is too often the wrong one, so none is named.
5. **Shared knowledge** adds the reputation of links, numbers and accounts, and similar campaigns.
6. **AI model, only when fiQ hesitates** and a key is set: it adds a probability, a category and an explanation in the reader's language. It is skipped only when fiQ is at least 92% sure of a scam, or at least 95% sure that the message is ordinary and no rule fired. Both figures were calibrated on kinds of scam the model had not been shown. Those answers are faster and free.
7. Evidence is combined as `1 − ∏(1 − weight)`, then averaged with the AI model under limits. The AI can turn an alarm into a warning, but never into silence, because a message can be written to fool a model.

The library is knowledge fiQ was given, not reports from people. It never counts as a report, never appears on the radar and never confirms a campaign.

| Level | Meaning |
|---|---|
| `LOW` | No sign found. The screen says this is not a guarantee. |
| `UNKNOWN` | Too little to judge |
| `ELEVATED` | Score from 0.35 |
| `HIGH` | Score from 0.68, with evidence besides the model |
| `CONFIRMED_CAMPAIGN` | Matches a campaign a moderator verified |

The result page separates these: score, model confidence, reputation, similarity and verification are different facts and are never merged into one number. It also states whether a model took part.

## The same scam in other words

Matching by wording fails when somebody rewrites or translates a scam. [`ScamKinds`](../backend/submission/src/main/java/ma/fiq/submission/service/analysis/ScamKinds.java) therefore learned what each of the 86 families asks and tells, in five ways of writing. It is a second small file inside the service, free and local. It is only consulted about messages that are already suspicious, and gives a name only when it is at least 50% sure.

1. fiQ names the scam: a near copy of the library first, then `ScamKinds`.
2. If it cannot, **and** the AI model is being asked anyway, the model receives fiQ's four best guesses and may pick one. This adds a few words to a call, never a call.
3. A report that shares no link, number or wording with a campaign joins one that tells the same named scam in the last 14 days. Three different people with the same name in that time open a candidate.

Such a link is a lead, not proof. It does not spread either: a message that resembles a report linked this way is itself only linked by meaning, until a moderator has read those reports and confirmed the campaign. In detail: it cannot make a calm message suspicious, never gives *confirmed campaign*, and moderators see "same scam, other words" on each report it brought. A campaign page shows one example per language. The same kind of scam is not always the same gang.

## Questions after a result

People do not stop at the result: "but he knows my name", "I already gave the code". They can ask, in any of the languages.

1. [`Topics`](../backend/submission/src/main/java/ma/fiq/submission/service/questions/Topics.java) compares the question with [examples of 23 topics](../backend/common/src/main/resources/library/questions.txt). If one clearly fits, the answer is ours, written and translated in advance, immediate and free. When something already happened, it leads to the matching first-aid page.
2. Only otherwise, and only with a key, an AI model is asked ([`question-v2.txt`](../backend/submission/src/main/resources/prompts/question-v2.txt)). It gets the message and the question with emails, phone, card and account numbers and codes hidden. It may also answer with the name of a topic, and then our answer is shown.
3. If there is no model, no allowance left or no usable answer, fiQ says that it is not sure and what is safe to do.

The model may not call a message safe when fiQ found a risk: such an answer is thrown away. Links are removed, subjects other than scams are refused, and the screen says when an AI wrote the answer. Questions are never stored; only their number is.

## What keeps the AI bill small

| Step | Effect |
|---|---|
| fiQ answers alone when it is sure, and most questions always | no call |
| Equal messages and questions, ignoring capitals and accents, come from cache for a day | no call |
| Naming the scam travels inside a call already being made | no extra call |
| Questions: short instructions, message cut at 700 characters, at most 700 tokens, little reasoning | a smaller call |
| `AI_QUESTIONS_PER_PERSON` (10 a day) and `AI_QUESTIONS_BY_VISITORS` (150 a day for all visitors together) | a ceiling |

*Administration → System* shows, for the last seven days, how many messages and questions were answered and how many AI calls that took.

## Disguised spellings

Before any rule reads a message, [`Disguise.java`](../backend/common/src/main/java/ma/fiq/common/text/Disguise.java) undoes the usual tricks: letters set apart (`s i f t l i`), lookalike letters of other alphabets, `1OO` for `100`, `c0de`, symbols inside words, and `site (dot) com`. Digits that Arabizi uses as letters are never changed. The same cleaned text feeds the matching between reports, so disguised copies join their campaign. A disguise next to a request is itself a reason (`DISGUISED_TEXT`). Words split at random places (`si ft li`) and amounts written in words are still left to the model.

## Links known to Google

With `SAFE_BROWSING_API_KEY`, up to three links of a message, and the address a followed link leads to, are looked up in Google Safe Browsing. Google receives four bytes of each fingerprint and never the link. A listed link is a strong reason (`LISTED_BY_GOOGLE`). A link that is not listed changes nothing and is never shown as safe: new scam sites take time to be listed. Answers are kept 5 minutes. Without a key, after 1.5 seconds, or when Google refuses, the check is skipped and the result is the usual one; `fiq.links` counts outcomes.

Safe Browsing is free for non-commercial use only. A commercial service needs Google Web Risk instead.

## Providers

| Variable | Default |
|---|---|
| `GROQ_API_KEY`, `GROQ_MODEL` | empty, `openai/gpt-oss-20b` |
| `OPENROUTER_API_KEY`, `OPENROUTER_MODEL` | empty, `openai/gpt-oss-20b:free` |
| `GROQ_SPEECH_MODEL` | `whisper-large-v3-turbo` |
| `AI_TIMEOUT`, `AI_ENABLED` | `12s`, `true` |
| `EMBEDDING_BASE_URL`, `EMBEDDING_API_KEY`, `EMBEDDING_MODEL` | empty: built-in embedding. A replacement must return 384 dimensions |

Groq is asked first, then OpenRouter, then rules decide alone. One provider is enough. For each call:

- a timeout, and at most four calls at once
- `429` pauses that provider for as long as it asks
- a circuit breaker opens after repeated failures and tries again after 45 seconds
- an answer that breaks the contract is requested once more, then counts as a failure
- equal messages are answered from cache for a day

The check on the landing page works the same way, but never opens links and stores nothing. It is limited to 10 a minute and 60 an hour per address.

When no model answers, a message about money, codes or cards that no rule recognised is shown as *not sure*, never as *no sign of a scam*.

Adding another OpenAI-compatible provider is one line in `submission/src/main/resources/application.yml`.

Administrators see the state, latency and token use of each provider under *Administration → System*.

## Prompt

The prompt is versioned in [`prompts/scam-v6.txt`](../backend/submission/src/main/resources/prompts/scam-v6.txt). The version is stored with each result. To change it, add a new file, update `PROMPT_VERSION`, then run the [evaluation](ai-evaluation.md) and compare.

The message is placed between two random tags and described as untrusted. The model must answer with JSON holding a probability, a category, tactics and an explanation. Values outside the allowed lists are dropped or rejected, and links in the explanation are removed.
