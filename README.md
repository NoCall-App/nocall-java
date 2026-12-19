# NoCall Java SDK

Official Java client for the [NoCall API](https://nocall.io): phone number lookup, who is calling, spam call and SMS scam checks, for phone numbers from every country.

> **Status: beta.** Install it from this repository; it is not in a package registry yet.

## Install

Java 11 or newer. Uses Gson for JSON.

```bash
git clone https://github.com/NoCall-App/nocall-java
cd nocall-java && mvn install
```

Then add it to your `pom.xml`:

```xml
<dependency>
  <groupId>io.nocall</groupId>
  <artifactId>nocall</artifactId>
  <version>0.1.0</version>
</dependency>
```

## Use

Create an API key in [your NoCall account](https://nocall.io/en/account#api) and set it as `NOCALL_API_KEY` on your server. Never put it in an app, a web page or a repository.

```java
import io.nocall.NoCall;
import io.nocall.NoCallResponse;

NoCall nocall = NoCall.fromEnv(); // reads NOCALL_API_KEY

NoCallResponse response = nocall.whoCalls("+12025550123", "US");
System.out.println(response.result().getAsJsonObject().get("risk"));
System.out.println(response.meta());
```

Every tool of the API works the same way: pass its name and its input.

```java
nocall.call("sms-check", Map.of("message", "Your parcel is held. Pay at https://example.invalid", "language", "en", "country", "GB"));
nocall.call("link-check", Map.of("url", "https://example.com/login", "country", "US"));
nocall.bulk("phone-risk", List.of(Map.of("phone", "+12025550123"), Map.of("phone", "+34600111222")));
nocall.account(); // credits left, free
```

The [API reference](https://github.com/NoCall-App/nocall-docs/blob/main/docs/api/api.md) lists all the tools, their input and their result. Missing data does not prove that a number is safe.

## Errors

```java
try {
    nocall.whoCalls("123", "US");
} catch (NoCallException error) {
    System.err.println(error.status() + " " + error.code() + " " + error.getMessage() + " " + error.requestId());
}
```

## Credits and retries

A lookup costs 1 credit. Invalid input and errors are free.

Network problems, server errors and short waits asked by the API are retried, 2 times at most. Each lookup carries one idempotency key and every retry reuses it, so it is not charged twice. An exhausted quota is never retried.

Change the timeout, the retries or the address with `NoCall.builder().apiKey(...).baseUrl(...).timeout(...).maxRetries(...).build()`.

## Links

- Guides and API reference: [NoCall-App/nocall-docs](https://github.com/NoCall-App/nocall-docs)
- OpenAPI: [api.nocall.io/v2/openapi.json](https://api.nocall.io/v2/openapi.json)
- Support: [support@nocall.io](mailto:support@nocall.io)

## License

[MIT](LICENSE) © Byteguard Sociedad Limitada
