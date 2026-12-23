# test/ssl/SingleCertValidatingFactoryTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SingleCertValidatingFactoryTests.scala
Verdict: S2
Coverage: original 10 test methods, port 10; missing: none

## Findings

- [S2] `testConnect` lines 70–80 (Scala) vs Java `testConnect` after-try-catch: In Java, `Assertions.fail()` throws `AssertionFailedError` which extends `Error`, not `Exception`, so it is NOT caught by the `catch (Exception e)` block and propagates cleanly as a test failure. In the Scala port, `fail()` is placed inside the outer `try` block; munit's `FailException` extends `Exception`, so it IS caught by `catch case e: Exception`, matched as neither `RuntimeException` nor `SQLException`, and re-wrapped as `new RuntimeException(e)`. The test still fails when no exception is thrown despite `expectedThrowable != null`, but the error message is wrapped and harder to read. Marked: no.

- [S2] `munitIgnore` (Scala line 25–26) vs `TestUtil.assumeSslTestsEnabled()` (Java `@BeforeAll setUp`): The port inlines the SSL-enabled check as `sys.env.getOrElse("PG_SSL_TESTS_ENABLED", "false") != "true"`, which is case-sensitive. `TestUtil.assumeSslTestsEnabled()` (the shared helper) uses `.toBoolean` which delegates to `java.lang.Boolean.parseBoolean` and is case-insensitive ("True", "TRUE" all enable the tests). Values such as "True" or "TRUE" would skip the tests via `munitIgnore` but would run them via `assumeSslTestsEnabled`. Marked: no.

## Accepted adaptations

- Cert paths resolved via `TestUtil.getSslTestCertPath` (using `PG_SSL_TEST_CERT_PATH` env var) instead of hardcoded relative `../certdir/` paths — marked with comment referencing approval on 2026-11-18; the relative path does not resolve from the sbt test process working directory.
- `munitIgnore` / munit `assume` replaces JUnit `@BeforeAll` + `assumeSslTestsEnabled` and JUnit `Assumptions.assumeTrue` — structurally equivalent skip mechanism.
- try-finally replaces try-with-resources for `Connection` — functionally equivalent resource cleanup.
- `assertEquals(obtained, expected)` argument order follows munit convention (swapped from JUnit) — standard munit idiom, semantics unchanged.
- `connectSSLWithValidationProperCertEnvVar` and `connectSSLWithValidationMissingEnvVar` use munit `assume` instead of `System.out.println + return` to skip — cleaner and semantically equivalent.
