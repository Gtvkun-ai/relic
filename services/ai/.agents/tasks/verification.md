# Verification — Fix GeminiRankClientTest (RELIC AI service)

## Command run (exact)

```
cmd /c "C:\Users\Gtvkun\Documents\GitHub\relic\backend\mvnw.cmd -f C:\Users\Gtvkun\Documents\GitHub\relic\services\ai\pom.xml clean test"
```

## Result

```
[INFO] Running com.relic.assistant.AiContractsTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO] Running com.relic.assistant.GeminiRankClientTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0
[INFO] Running com.relic.assistant.KeyRotatorTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] Results:
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] BUILD SUCCESS
```

- **BUILD SUCCESS**, Failures: 0, Errors: 0 across all three test classes.
- GeminiRankClientTest: all 5 cases pass (429→rotate; 503 retry 3× same key then rotate;
  401 drop key from session; all-401→AiUnavailableException; no keys→AiUnavailableException).
- MockRestServiceServer now intercepts the HTTP requests (no more `0 request(s) executed`).

## Changes made

1. **New `AiClientConfig.java`** (`@Configuration`): `@Bean RestClient geminiRestClient(...)`
   builds a `JdkClientHttpRequestFactory` with connect-timeout 2s / read-timeout 6s — the
   exact transport config that used to live in the `GeminiRankClient` constructor, moved
   verbatim so production timeouts are unchanged.
2. **`GeminiRankClient`**: constructor now receives a ready-built `RestClient http` instead
   of a `RestClient.Builder`; removed the `HttpClient`/`JdkClientHttpRequestFactory` build
   and the two now-unused imports. The mock factory the test binds is no longer overwritten.
   All key-rotation / error-classification / backoff / fallback logic in `complete()` and
   `callOnce()` is untouched; `KeyRotator` untouched.
3. **`GeminiRankClientTest.harness()`**: builds a mock-bound `RestClient` via
   `MockRestServiceServer.bindTo(builder).build()` and passes `builder.build()` to the new
   constructor. Each test case's expectations and semantics are unchanged.

## Deviation from the plan (URL-join bug surfaced by the now-working mock)

Once the mock intercepted requests, it exposed a pre-existing URL-join issue: RestClient
concatenates `baseUrl` + a no-leading-slash relative URI without inserting a separator, so
base `.../v1beta/openai` + `chat/completions` produced `.../v1beta/openaichat/completions`.
Fix: normalize the baseUrl to end with `/` in both `AiClientConfig` (`baseUrl.endsWith("/")
? baseUrl : baseUrl + "/"`) and the test harness (`baseUrl(BASE + "/")`). Requests now land
on `.../v1beta/openai/chat/completions`, the correct Gemini OpenAI-compatible endpoint and
exactly what the test matchers assert. No timeout, REST/JSON contract, or test-case meaning
was changed; `application.yml` (`relic.ai.base-url`, `relic.ai.model`, `RELIC_AI_KEYS`) is
unchanged — the bean normalizes the trailing slash at build time.

## Confirmed unchanged

- `AiController` still maps `AiUnavailableException` (any RuntimeException from `ranker.rank`)
  to HTTP 503.
- `AiRanker` injects `GeminiRankClient` directly — no change needed.
- Production per-request timeouts preserved: connect 2s, read 6s.
