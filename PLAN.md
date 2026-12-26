# Plan: Scala Native PostgreSQL JDBC Driver

## Overview

Port the PostgreSQL JDBC driver (pgjdbc) to Scala Native as a **direct, faithful port of pgjdbc itself**, including its own v3 wire-protocol implementation, with the official pgjdbc test suite ported to munit as the correctness benchmark.

This is a **drop-in replacement**: same `org.postgresql.*` packages, same public and internal API, same behavior. Every pgjdbc class is ported, the protocol layer included (`PGStream`, `QueryExecutorImpl`, `ConnectionFactoryImpl`, authentication, cancel, COPY, replication). We are not building a "simplified" or "minimal" driver.

> **Direction change (2026-10).** The original plan backed the driver with libpq via sn-bindgen bindings. That
> direction is abandoned. A benchmark (`scala-native-jdbc-postgres-bench`) showed libpq is not faster than
> pgjdbc's own protocol code: results are network- and decoding-bound, and libpq's
> materialize-then-copy result model adds overhead. Mapping pgjdbc semantics onto libpq's narrower API
> (server-prepared statements, per-column binary transfer, multi-statement results, portals and fetch size,
> timeouts, socket-level behavior) also produced most of the compatibility gaps. Code written for the libpq plan is being re-ported from pgjdbc; see
> `.rescale/data/` (`re-scale db migration|audit|issues`) for the per-file status.

## Architecture

```
┌─────────────────────────────────────────────────────────┐
│                    JDBC Interface Layer                  │
│  (java.sql.Driver, Connection, Statement, ResultSet...) │
└──────────────────────────┬──────────────────────────────┘
                           │ implements
┌──────────────────────────▼──────────────────────────────┐
│     scala-native-jdbc-postgres (org.postgresql.*)        │
│  jdbc.*: PgConnection, PgStatement, PgPreparedStatement, │
│  PgResultSet, PgDatabaseMetaData, ... (ported 1:1)       │
└──────────────────────────┬──────────────────────────────┘
                           │
┌──────────────────────────▼──────────────────────────────┐
│   core / core.v3: QueryExecutorImpl, PGStream,           │
│   ConnectionFactoryImpl, auth (MD5, SCRAM), COPY,        │
│   replication — pgjdbc's v3 protocol, ported 1:1         │
└──────────────────────────┬──────────────────────────────┘
                           │
┌──────────────────────────▼──────────────────────────────┐
│   Scala Native javalib: java.net.Socket, java.io, ...    │
│   + native shims where javalib has gaps (TLS, crypto)    │
└─────────────────────────────────────────────────────────┘
```

---

## Key Principles

1. **Port, don't redesign.** Each pgjdbc class is ported line for line. Divergence is allowed only where Scala Native lacks a JDK facility, and then only behind the same API, with a comment explaining why.
2. **Scala Native is NOT single-threaded.** Thread safety must be handled properly. Keep pgjdbc's locking (`ResourceLock`, connection locks) as-is.
3. **Text and binary are equal paths.** pgjdbc's binary transfer (per-OID send/receive sets, `binaryTransfer*` properties) is ported as-is.
4. **Platform gaps are filled below the API, not by dropping features.** If pgjdbc needs a JDK facility Scala Native lacks, add a minimal native shim with the JDK-shaped API pgjdbc expects. Never stub out the pgjdbc feature.

---

## Phase 0: Repository Setup ✅ DONE

### 0.1 Clone pgjdbc as a git submodule ✅
Cloned as submodule at `vendor/pgjdbc`, pinned to `REL42.7.10`.

### 0.2 Set up sn-bindgen-examples for libpq bindings ✅ (superseded)
Cloned as submodule at `vendor/sn-bindgen-examples`. The generated bindings now live in the
`scala-native-libpq` module. Since the 2026-10 direction change the driver must not depend on libpq;
the module is kept only for the raw-libpq baseline in `scala-native-jdbc-postgres-bench` and can be
removed once the protocol port is benchmarked.

### 0.3 Create the postgres module structure ✅
Created directory structure:
```
scala-native-jdbc-postgres/
  src/main/scala/com/github/lolgab/jdbc/postgres/internal/
    libpq.scala              (generated bindings, copied from sn-bindgen-examples)

scala-native-jdbc-postgres-tests/
  shared/src/test/scala/tests/    (cross-platform test suites go here)
  jvm/src/test/scala/tests/       (JVM-only: testcontainers setup)
  native/src/test/scala/tests/    (Native-only setup if needed)
```
Using `CrossType.Pure` — same tests run on both JVM and Native.

### 0.4 Update build.sbt ✅
- Added `scala-native-jdbc-postgres` module with `VcpkgNativePlugin` for libpq
- Added `scala-native-jdbc-postgres-tests` cross-project (`CrossType.Pure`)
- Added `sbt-vcpkg-native` plugin (v0.0.21) to `project/plugins.sbt`
- JVM test deps: pgjdbc 42.7.10
- Service provider configured for `PostgresDriver`
- Verified with `sbt projects` — all modules load correctly

### 0.5 PostgreSQL test database ✅
Using docker-compose (`docker-compose.yml`) to run PostgreSQL 16.
Both JVM and Native tests connect to the same external database via env vars:
`PG_TEST_URL` (default `jdbc:postgresql://localhost:5432/test`), `PG_TEST_USER` (default `test`), `PG_TEST_PASSWORD` (default `test`).

---

## Phase 1: Build & Validate pgjdbc ✅ DONE (superseded)

**Original goal:** Build pgjdbc from source and extract the jar.

**Resolution:** Using the published Maven artifact `org.postgresql:postgresql:42.7.10` directly as a JVM test dependency instead of building from source. The submodule at `vendor/pgjdbc` (pinned to `REL42.7.10`) serves solely as a test suite donor for reading test source code — we never build it.

---

## Phase 2: Analyze pgjdbc Class Structure

**Goal:** Map the dependencies between pgjdbc classes, and between tests and classes, to support porting.

We implement **everything that pgjdbc does**. This is a direct port, not a subset.

### 2.1 What the analysis is (and isn't) used for

The first iteration sorted the whole dependency graph topologically and ported it in waves (`MIGRATION.md`).
That worked for the leaves, but it doesn't drive the order any more, for these reasons:

- **The core is one large cycle.** Wave 5 is 32 mutually dependent types (`clusters.sc` collapses into one
  giant cluster). A topological order says nothing about the order inside a cycle, and that is where the
  engine work is.
- **Bottom-up across a cycle forces stubs.** Code was written against interfaces whose implementations didn't
  exist yet ("stub — full implementation in Wave N"). Several of those stubs survived and later hid simplifications.
- **Tests come last.** Sub-wave 5.7 alone unblocked 31 suites. Almost no runtime feedback arrives until nearly
  everything is written, so unverified shortcuts accumulate.
- **Compilation is no longer the constraint.** All but 30 files exist and compile. The constraint now is
  "what runs end to end against a real server".
- **Import graphs miss runtime dependencies.** pgjdbc loads classes by name through `ObjectFactory`
  (SSL and socket factories, authentication plugins, configured via connection properties). These edges are not in the import graph.

The dependency analysis is still used for three things:

1. **Finding the cycles** (strongly connected components) that must be ported as one unit, completely, with no stubs.
2. **Computing each test suite's closure:** the set of main-source files it needs. **Static closures turned out
   useless** (`slices.sc`, 2026-11-13): every suite reaches the same ~246 of 289 files through `Driver`, and the
   engine plus the JDBC layer form one 68-file strongly connected component. Closures are therefore measured
   **at runtime**: each suite runs on the JVM against real pgjdbc 42.7.10 with JaCoCo, and the closure is the set
   of pgjdbc files it actually executes (`coverage.sc`, 2.2). This picks the next slice (Phase 5).
3. **Ordering files within a slice:** dependencies first, cycle members together.

### 2.2 Analysis tooling

> These scripts, their outputs, the coverage project and `MIGRATION.md` were deleted on 2026-12-26, once the port was
> done. They are in git history at `5b1983b`.

- `depgraph.sc` — import and same-package dependency graph (`pgjdbc-deps.dot`)
- `type-tests.sc` — type → tests and test → types (`type-tests.json`)
- `clusters.sc` — connected components over the graph plus test references (`clusters.json`)
- `slices.sc` — static graph (imports, same-package names, FQCNs, string literals), Tarjan SCCs and per-suite
  closures joined with re-scale status. Useful for the SCCs; its closures are degenerate (see 2.1).
- **Runtime coverage (the slice picker):**
  - `sbtn scala-native-jdbc-postgres-coverage/test` runs every ported suite on the **JVM** against pgjdbc 42.7.10,
    one forked JVM per suite with the JaCoCo agent, writing `scala-native-jdbc-postgres-coverage/target/coverage/<Suite>.exec`.
    The project (in `build.sbt`, not aggregated) copies the test sources with `.ignore` removed, except tests that
    pgjdbc itself marks `@Disabled`. Takes about 5 minutes. This is the one sanctioned JVM test run: it measures
    pgjdbc, it does not test our driver.
  - `scala-cli run coverage.sc -- [--suite S] [--file org.postgresql.x.Y] [--core-anchor FQCN] [--outcomes LOG]`
    reports files executed per suite with their re-scale status, the core every connecting suite executes, and a
    greedy order (next suite = fewest additional unported files). Writes `target/coverage/methods.tsv`
    (per suite, the pgjdbc methods executed).
  - Caveats: closures are per file, not per method (fine, because a slice ports whole files); a suite that fails on
    the JVM under-reports its closure, so check the outcome column; Native-only platform shims (2.3) are not visible.

### 2.3 Scala Native platform gaps (verified 2026-11-12, Scala Native 0.5.8)

pgjdbc relies on JDK facilities that Scala Native's javalib does not always provide. Where one is missing
or broken, it gets a shim exposing the JDK-shaped API pgjdbc expects, so the ported pgjdbc code stays 1:1.
**Policy: prefer a larger executable over failures at runtime.** Bundle data (time-zone database, charset
tables) instead of degrading or depending on what the host happens to provide.

**How this was verified.** A Native program that references all 245 JDK classes pgjdbc's main sources
import was linked against javalib 0.5.8: 115 are missing. A runtime probe then exercised sockets, crypto and
other facilities against the docker PG 16. It performed a full v3 startup with SCRAM-SHA-256 (crypto from
OpenSSL libcrypto) and ran `select 1` over plain `java.net.Socket`. The probes were throwaway scala-cli
programs and are not in the repo.

| pgjdbc needs | Used for | Finding | Decision |
|---|---|---|---|
| `java.net.Socket`, timeouts, buffer sizes | `PGStream`, connect/socket timeouts, cancel | **Works.** Connect timeout honoured; a read timeout leaves the socket usable (`hasMessagePending` relies on it); `close()` from another thread unblocks a blocked read; `UnknownHostException`/`ConnectException` as on the JVM | use as is |
| `MessageDigest`, `Mac` (HMAC), `SecretKeyFactory` (PBKDF2), `SecureRandom` | MD5 and SCRAM-SHA-256 auth | **Missing** (all of `java.security` crypto and `javax.crypto`) | JDK-shaped shims over **OpenSSL libcrypto** bindings (verified: SHA-256, MD5, HMAC, PBKDF2, `RAND_bytes`). **Slice 1** |
| `com.ongres.scram:scram-client:3.2` | SCRAM (`ScramAuthenticator`, `PasswordUtil`) | third-party library shaded into pgjdbc, not in `vendor/pgjdbc` | port it 1:1 (scram-common, scram-client, saslprep/stringprep) on top of the crypto shims. **Slice 1** |
| `java.text.Normalizer` (NFKC) | SASLprep in the scram port (`Stringprep`) | **Broken** in scala-java-locales 1.5.4. It links a system `libutf8proc`. It passes a NUL-terminated C string, so text after U+0000 is lost. Its UTF-8 encoder throws `MalformedInputException` on an unpaired surrogate, where the JDK throws nothing and SASLprep raises `IllegalArgumentException` | **Done (Slice 1):** utf8proc 2.9.0 C sources are bundled in `scala-native-jdbc-postgres/src/main/resources/scala-native/utf8proc/` (MIT). A `java.text.Normalizer` shim in the postgres module shadows the library's class. It calls `utf8proc_map` with an explicit length and copies unpaired surrogates through unchanged. Tested in `NormalizerShimTest` |
| Java object serialization (`ObjectOutputStream`/`ObjectInputStream`) | `MiscTests` checks that `PSQLException`/`PSQLWarning` serialize; `ds.*` data sources' `writeObject`/`readObject` (JNDI storage) | **Not available.** Needs runtime reflection, class descriptors and `serialVersionUID`; javalib has no object streams, and the core module's `ObjectOutputStream` is a stub that throws | **Decided (Slice 1, user-approved 2026-11-15):** not emulated. The two `MiscTests` checks are skipped on Native with `assume(!TestUtil.isScalaNative, TestUtil.NoJavaSerialization)` (rationale in `TestUtil`); classes keep `Serializable` and pgjdbc's fields. **Slice 3:** `BaseDataSource.initializeFrom` (pgjdbc deep-copies the base fields through a serialization round trip) copies the same six fields directly, marked `// Scala Native:`; `writeObject`/`readObject` hooks stay 1:1 and are unreachable on Native |
| `javax.net.ssl.*`, `KeyStore`, `java.security.cert.*`, `PKCS8EncodedKeySpec`, `javax.crypto.Cipher` | `ssl.*`, `MakeSSL`, `sslmode`, client keys | **Missing** | **Done (Slice 9, 2026-11-18):** SSLSocket-shaped shim over **OpenSSL libssl** (same library as the crypto), see `docs/SSL.md` |
| Time zones (`ZoneId`, `TimeZone`) | session `TimeZone` startup parameter, `TimestampUtils` | without tzdb only UTC exists (`ZoneId.of("Europe/Warsaw")` throws). With `scala-java-time-tzdb` all 590 zones work. **The system default is not detected:** `TimeZone.getDefault`/`ZoneId.systemDefault` return UTC even with `TZ` set | depend on `scala-java-time-tzdb`; add a startup shim that reads `TZ`, else the `/etc/localtime` symlink, and calls `TimeZone.setDefault` (verify `ZoneId.systemDefault()` follows it). **Slice 1** |
| `Charset.forName` beyond UTF-8/US-ASCII/ISO-8859-1/UTF-16 | `Encoding` (about 30 PG encodings → Java charsets), `allowEncodingChanges`, `EncodingPredictor`, `PgClob` | **Missing**; Scala Native has no `CharsetProvider`, and no library provides one. pgjdbc always sends `client_encoding=UTF8`, so only these paths need other charsets | a bundled `CharsetProvider` with tables generated from the JVM codecs at build time: single-byte (ISO-8859-x, Cp125x, Cp866, KOI8-R/U, MS874) and CJK (EUC_JP/CN/KR/TW, MS932/SJIS, Big5/MS950, GBK/MS936, MS949, Johab), round-trip tested against the JVM. Not from JDK sources (GPL). Charset slice |
| `ReferenceQueue.remove(timeout)`, `PhantomReference` | `LazyCleanerImpl` (cleanup of leaked connections, streams, temp files) | **Broken in javalib.** `remove(timeout)` computes `wait((deadline - now()).min(0L))`, i.e. `wait(0)`, and blocks forever. `PhantomReference` drops its referent and queue and is never enqueued; only `WeakReference` is GC-integrated | shim: `LazyCleanerImpl.Node` extends `WeakReference`, and the cleaner thread uses `poll()` plus a timed wait instead of `remove(timeout)`, marked `// TODO: fix upstream when proven correct`. Then report or fix both in Scala Native |
| `java.util.logging.*` | logging in about 35 files | **Missing**; the repo has a 46-line shim (`Logger`, `Level`, `LogRecord`) | complete the shim to the API pgjdbc uses (`Handler`, `Formatter`, `SimpleFormatter`, `ErrorManager`, `LogWriterHandler`'s needs). **Slice 1** for what its files use |
| `Calendar`, `GregorianCalendar`, `Timer`/`TimerTask`, `MessageFormat` | `TimestampUtils`, `SharedTimer` (query timeouts), `GT` | **Missing**; the repo has thin shims (157/200/37/86 lines) | audit and complete the shims as the slices that need them come up |
| `java.lang.reflect.*`, `java.lang.invoke.*` | `ObjectFactory.instantiate` (`socketFactory`, `sslfactory`, auth plugins), `Proxy` wrappers | **Missing**; `Class.forName` works | Scala Native reflective instantiation (`@EnableReflectiveInstantiation`) for the classes the driver ships; decide per feature |
| `javax.naming.*` | `ds.*` JNDI `Referenceable` | **Missing**; the repo has minimal shims (`Reference`, `StringRefAddr`, `Referenceable`, `ObjectFactory`, a `Context` with `lookup` only) | **Decided (Slice 3, user-approved 2026-11-16):** the driver keeps `getReference`/`setFromReference`/`PGObjectFactory` 1:1 (tested on Native by `BaseDataSourceFailoverUrlsTests`). `BaseDataSourceTests.testJndi` runs on both platforms: its JNDI round trip lives in `PlatformTestAccess.jndiRebindAndLookup`, through pgjdbc's MiniJndiContext and `InitialContext` on the JVM, and on Native (no `InitialContext`, reflective factory construction or `MarshalledObject`) as the same `Referenceable` -> `getReference()` -> object-factory steps with the factory class name matched explicitly to `PGObjectFactory` (Slice 6 follow-up, 2026-11-17) |
| `java.beans.Introspector`, `Method.invoke` | `PGPropertyTests.dataSourceProperties` (every `PGProperty` has a bean getter and setter on `PGSimpleDataSource`) | **Missing** | **Decided (Slice 3, user-approved 2026-11-16):** `PlatformTestAccess.beanProperties[T]`: `Introspector` on the JVM, a compile-time macro (`.native/src/test/scala/tests/BeanIntrospection.scala`) on Native with the same naming and pairing rules |
| Primitive array class names | `ResultSetMetaDataTests.testClassesMatch` (`getColumnClassName` vs `getObject(i).getClass().getName()`) | Native keeps `byte[]` as its own class but names it `scala.scalanative.runtime.ByteArray`, not `[B`; the driver still reports `[B` as JDBC requires | `PlatformTestAccess.jvmClassName` maps the eight primitive array classes to JVM names by class identity (user-approved 2026-11-17) |
| `java.lang.StrictMath` | pgjdbc `ResultSetTest` (`nextUp`/`nextDown`) | **Missing** in javalib 0.5.12 | partial core shim with the exact IEEE operations (`nextUp`/`nextDown`/`nextAfter`) delegating to `Math`; no transcendental functions (fdlibm bit-exactness) |
| `System.setProperties` | `PGPropertyTests.isPresentWithParseURLResult` | **Missing** in javalib 0.5.12; `getProperties()` returns the live object | `PlatformTestAccess.setSystemProperties`: the JVM calls it, Native checks the argument is the live object and does nothing (user-approved 2026-11-16) |
| `javax.security.auth.*` (JAAS), `org.ietf.jgss`, SSPI | `gss.*`, `sspi.*` | **Missing** | defer; scope decision |
| `javax.xml.*`, `org.xml.sax` | `PgSQLXML`, `xml.*` | **Missing**; the repo has stubs | defer; scope decision |
| `java.awt.Point` | `PGpoint.setLocation(Point)` (deprecated) | **Missing** | **Done (Slice 6, 2026-11-17):** shimmed in the core module (`scala-native-jdbc/src/main/scala/java/awt/Point.scala`, written from the Java SE API spec; `Point` members only, no `Point2D`) |
| `java.util.EventObject`, `java.util.EventListener` | `javax.sql.ConnectionEvent`/`ConnectionEventListener` (core shims), `PGPooledConnection`, `PGPoolingDataSource` (reached from `PGObjectFactory`) | **Missing** in javalib 0.5.12 | **Done (Slice 6 follow-up, 2026-11-17):** shimmed in the core module from the Java SE API spec; found when `testJndi` started linking `PGObjectFactory` on Native |
| `java.net.IDN`, `java.net.URL`, `ObjectInputStream`/`ObjectOutputStream`, `Console` | `PGjdbcHostnameVerifier`, `PGProperty`/`Driver` (config URLs), serialization, `PGJDBCMain` | **Missing** | shim or decide per file when its slice comes up |
| `HashSet.containsAll` / `HashSet.equals` | tests comparing sets (`MultiHostsConnectionTests`); any set equality | **Broken in javalib 0.5.12** (latest release): `containsAll` is `c.iterator().scalaOps.forall(contains)` and the eta-expanded `contains` throws `UndefinedBehaviorError` for any non-empty argument, so `equals` (via `AbstractSet.equals`) fails for every `HashSet`/`LinkedHashSet`. Reproduced standalone (Slice 10, 2026-11-18). A shadowing shim is not possible: javalib's `LinkedHashSet` overrides `inner: mutable.Set[Box[E]]` with javalib's package-private `Box`, which cannot be named outside the jar | the driver never calls them; `MultiHostsConnectionTests` compares sorted lists, marked `// Scala Native:`. TODO: report upstream |
| GC reachability (Immix, conservative stack scanning) | `LazyCleanerTests` (leak detection after `System.gc()`) | Objects allocated or referenced in the current stack frame can stay reachable through stale stack slots, so weak references to them are never cleared; objects allocated and registered in a non-inlined helper are collected (verified standalone) | `LazyCleanerTests` allocates and registers in `@noinline` helpers, marked `// Scala Native:` (Slice 10) |
| `java.util.concurrent`, locks, atomics, regex, `Base64`, `java.time` (scala-java-time) | locking, parsing, dates | **Work** (`Condition.await` with timeout, daemon threads, pgjdbc's regexes) | use as is |

### 2.4 Historical deliverable

The wave plan in `MIGRATION.md` is the output of the first iteration. Its dependency data is still accurate,
but its ordering and checkboxes are superseded by Phase 5 and by re-scale's per-file status.

---

## Phase 3: Port Test Suite to Scala/munit

**Goal:** Port ALL pgjdbc JUnit 5 tests to Scala munit, validate them against the real pgjdbc jar on JVM.

**Tracking:** `PGJDBC_TESTS_TO_MIGRATE.md` is the single source of truth for what's done and what remains. Each line is a pgjdbc test file path; lines ending with `DONE` have been ported and verified.

**Scope:** All test files under `vendor/pgjdbc/pgjdbc/src/test/java/org/postgresql/test/` except `ssl/`, `sspi/`, `gss/`, `osgi/`, and `plugin/` directories.

### 3.1 Test infrastructure ✅ DONE

Created `TestUtil.scala`, `BaseTest.scala`, and `SmokeTest.scala` in `scala-native-jdbc-postgres-tests/src/test/scala/tests/`.

### 3.2 How to port a test file

1. **Read the original Java test** in its entirety. Understand every `@Test` method, helper method, setup/teardown, and parameterization.

2. **Translate to Scala/munit** following the pattern mapping below. Port ALL tests — never skip a test because it uses pgjdbc internals.

3. **Verify against pgjdbc on JVM:** `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.FooTests"`

4. **Mark DONE** in `PGJDBC_TESTS_TO_MIGRATE.md` by appending ` DONE` to the line.

### 3.3 Where to put ported tests

- Each pgjdbc test file becomes a Scala file in `scala-native-jdbc-postgres-tests/src/test/scala/tests/`.
- Naming: `FooTest.java` → `FooTests.scala` (add trailing `s`).
- Related tests from different JDBC levels (jdbc2/jdbc3/jdbc4/jdbc42) that test the same concept MAY be merged into one Scala file (e.g. `jdbc2/BlobTest` + `jdbc4/BlobTest` → `BlobTests.scala`). When merging, mark ALL source files as DONE.
- Tests from `jdbc2/optional/` subdirectory should keep their logical grouping.

### 3.4 Pattern mapping: JUnit 5 → munit

| pgjdbc pattern | munit equivalent |
|---------------|------------------|
| `@Test` | `test("name") { ... }` |
| `@BeforeEach` / `@AfterEach` | `FunFixture` or `override def beforeEach/afterEach` |
| `@BeforeAll` / `@AfterAll` | `override def beforeAll/afterAll` |
| `@ParameterizedClass` + `@MethodSource` | Generate test variants: `for mode <- List("regular", "binary") do test(s"name ($mode)") { ... }` |
| `Assumptions.assumeTrue(cond)` | `assume(cond, "reason")` |
| `@EnabledForServerVersionRange` | `assume(serverVersion >= ...)` at test start |
| `assertEquals(expected, actual)` | `assertEquals(actual, expected)` — **munit swaps argument order!** |
| `assertTrue(x)` | `assert(x)` |
| `assertFalse(x)` | `assert(!x)` |
| `assertNull(x)` | `assert(x == null)` or `assertEquals(x, null)` |
| `assertNotNull(x)` | `assert(x != null)` |
| `assertArrayEquals(a, b)` | `assert(java.util.Arrays.equals(a, b))` |
| `assertThrows[T] { ... }` | `intercept[T] { ... }` |
| `try { ...; fail() } catch { case e: T => ... }` | `intercept[T] { ... }` |
| `BaseTest4` (extends with connection) | `extends BaseTest` with `conn` or custom `FunFixture` |

### 3.5 Verification checklist for each ported file

Before marking a test DONE, verify:

- Every `@Test` method has a corresponding `test(...)` — count them
- Every assertion is preserved (not weakened or dropped)
- `assertEquals` argument order is swapped (munit: obtained first, expected second)
- `assertFalse` → `assert(!x)`, not `assert(x)`
- Exception expectations use `intercept[T]`
- Setup/teardown logic is fully ported
- Parameterized variants generate the correct number of test cases
- Resource cleanup (try-finally, close calls) is preserved
- All tests pass on JVM: `sbtn "scala-native-jdbc-postgres-testsJVM/testOnly tests.XxxTests"`

---

## Phase 4: Mark All Tests as Ignored ✅ DONE

**Goal:** Prepare for incremental driver implementation.

### 4.1 Ignore all ported tests ✅
Added `.ignore` to every test across all 135 test files (5334 tests total).
Handled multiple patterns: `test("name".ignore)`, `fixture.test(("name" + suffix).ignore)`, `fix.test((prefix + "name").ignore)`, `fixture.test(tc.name.ignore)`, and multi-line `test(` definitions.

### 4.2 Verify ignored state ✅
Ran the test suite on JVM:
- Total: 5334 ignored, 0 passed, 0 failed
- Test suite compiles cleanly and is ready for incremental enabling

---

## Phase 5: Implement the Driver

**Goal:** Port every pgjdbc class 1:1 to Scala Native, protocol layer included, in **vertical slices
chosen by the tests they enable**. Every slice ends with more tests running and passing on Native.

### 5.1 How a slice works

A slice is a set of main-source files that, once fully ported, lets a group of test suites run on Native.

1. **Pick the slice** (5.3): a target group of test suites plus the not-yet-ported files in their closure (2.1).
2. **Order files within the slice:** dependencies first, cycle members together. Leaves can go first at any time.
3. **Port each file completely**, line for line from `vendor/pgjdbc/pgjdbc/src/main/java/...` (`/migrate-class`,
   re-scale `port-implementer`). **No stubs inside a slice.** If a file needs something outside the slice, that
   thing joins the slice.
4. **Audit each file** against the original (re-scale `port-auditor`, `re-scale enforce compare --strict`,
   `re-scale enforce shortcuts`). Fix and re-audit until it passes, then record the verdict with `re-scale db audit set`.
5. **Enable the slice's tests:** remove `.ignore` from the target suites' tests (keep it where pgjdbc has `@Disabled`).
   Run on **Scala Native only**.
6. **Fix until green.** Fix the port, never the tests. A test that fails only because of a genuine platform
   limitation gets `.ignore`, a comment and a re-scale issue.
7. **Close the slice:** `re-scale db migration set <source> --status ported` for each file; resolve its issues.

A slice is done only when its target suites pass. A file is "ported" only when it passes the audit **and**
tests that exercise it run green.

### 5.2 State of the existing code (audit 2026-10-29)

Most of the JDBC-facing layer (`jdbc.*`, `util.*`, `core.*` data types, `replication.fluent.*`, `geometric.*`, `largeobject.*`) was ported 1:1 and can be kept. The rest
was written for the libpq plan and must be re-ported from pgjdbc:

- **Engine (libpq-coupled):** `core.PGStream`, `core.v3.QueryExecutorImpl` (46% of original size, 58 identifiers missing).
- **Simplified with "libpq handles it":** `core.v3.ConnectionFactoryImpl`, `core.QueryExecutorBase` (cancel),
  `core.v3.ScramAuthenticator`, `util.PasswordUtil`, `ssl.*`, `gss.*`, `sspi.*`, `jdbcurlresolver.*`, `Driver`.
- **Not ported at all (protocol infrastructure skipped because of libpq):** `core.VisibleBufferedInputStream`,
  `core.CommandCompleteParser`, `core.PGBindException`, `core.v3.DescribeRequest`, `gss.GSSInputStream`,
  `jdbc.PgConnectionCleaningAction`, `util.PSQLWarning`, `util.internal.IntSet`, plus `osgi.*`, `translation.*`.
- **Stubs left for later waves:** `jdbc.PgPreparedStatement` (2% of original), `jdbc.PgCallableStatement`,
  `jdbc.PgDatabaseMetaData` (essentially empty), `jdbc.PgArray`, `jdbc.PgSQLXML`, `jdbc.PgParameterMetaData`,
  `jdbc.TimestampUtils` (26%).

Exact per-file status: `re-scale db migration list`, `re-scale db audit list --status major_issues`,
`re-scale db issues list`.

### 5.3 Choosing slices

**Slice 0 — platform check ✅ DONE (2026-11-12).** Results and decisions are in 2.3. The TLS/crypto backend
is OpenSSL (libcrypto now, libssl for the SSL slice).

**Slice 1 — the protocol core (one cycle, ported as a unit).** Goal: connect, run a simple query, read a
`ResultSet`, close, all through pgjdbc's own protocol code. This removes the driver's dependency on `scala-native-libpq`.
Files, measured with runtime coverage (2.2, run of 2026-11-14, all 137 suites green on the JVM):

- **The core: 95 files executed by every one of the 115 suites that run a query.** 32 are `ported` (unverified
  until tests pass), 29 are the shaded ongres scram/saslprep/stringprep classes, and 34 still need work:
  - needs rewrite: `core.PGStream`, `core.v3.QueryExecutorImpl`
  - not started: `core.VisibleBufferedInputStream`, `core.CommandCompleteParser`, `jdbc.PgConnectionCleaningAction`, `util.internal.IntSet`
  - in progress: `Driver`, `core.AsciiStringInterner`, `core.CachedQuery`, `core.CachedQueryCreateAction`, `core.Parser`,
    `core.ProtocolVersion`, `core.QueryExecutorBase`, `core.QueryExecutorCloseAction`, `core.ResultHandlerBase`,
    `core.SocketFactoryFactory`, `core.v3.ConnectionFactoryImpl`, `core.v3.ScramAuthenticator`,
    `core.v3.SimpleParameterList`, `core.v3.SimpleQuery`, `core.v3.replication.V3ReplicationProtocol`,
    `hostchooser.HostRequirement`, `jdbc.AutoSave`, `jdbc.EscapeSyntaxCallMode`, `jdbc.GSSEncMode`, `jdbc.PgConnection`,
    `jdbc.PreferQueryMode`, `jdbc.SslMode`, `jdbc.SslNegotiation`, `jdbc.TimestampUtils`, `jdbc.TypeInfoCache`,
    `util.HostSpec`, `util.LruCache`, `util.PGPropertyUtil`
- **Plus, to run a plain `Statement` and read a `ResultSet`:** `core.BaseQueryKey`, `core.Field`, `core.EncodingPredictor`,
  `jdbc.FieldMetadata`, `jdbc.PgResultSet`, `jdbc.PgStatement`, `util.PSQLWarning`; and for `DriverTests`
  `jdbcurlresolver.PgPassParser`, `jdbcurlresolver.PgServiceConfParser`.

Not in Slice 1's closure, contrary to the first guess: `core.PGBindException` (only `PreparedStatementTests`),
`core.v3.DescribeRequest` (prepared-statement paths, 40 suites), and `util.PasswordUtil` and `util.MD5Digest`, which no
ported suite executes at all (the docker PG uses SCRAM; pgjdbc's `PasswordUtilTest` is not ported yet).
Platform work in this slice (2.3): libcrypto bindings and the `MessageDigest`/`Mac`/`SecretKeyFactory`/`SecureRandom`
shims; the ongres scram-client port; `scala-java-time-tzdb` and the system-default time-zone shim; the
`java.util.logging` shim completed as far as these files need; the `LazyCleanerImpl` reference-queue shim if
`PgConnection`'s cleaning action is in the closure.
The docker PG uses `scram-sha-256` for TCP connections, so SCRAM is required to connect at all.
Target suites (each needs nothing outside the list above): `SmokeTest`, `MiscTests`, `ServerErrorTests`, `NotifyTests`,
`ParameterStatusTests`, `ClientInfoTests`, `DateStyleTests`, `SocketTimeoutTests`, `NetworkTimeoutTests`,
`LoginTimeoutTests`, `ConnectTimeoutTests`, `QueryExecutorTests`, `DriverTests`, plus the unit suites over core files
(`CompositeQueryParseTests`, `SqlCommandParseTests`, `EncodingTests`, `UTF8EncodingTests`, `LruCacheTests`,
`HostSpecTests`, `TimestampUtilsTests`, ...).

**Slice 2 — prepared statements**, the obvious next step: `jdbc.PgPreparedStatement` (2% ported), `jdbc.EscapedFunctions2`,
`core.v3.DescribeRequest`, `core.Oid` enable `StatementTests`, `ConnectionTests`, `IsValidTests` and `QuotationTests`.

**Slice 3 — data sources and already-ported suites** (2026-11-16): `ds.common.BaseDataSource` re-ported 1:1 (the old file was a
libpq-era rewrite); `PGSimpleDataSource`, `PGConnectionPoolDataSource`, `PGObjectFactory` checked 1:1; audits pass. Enabled
`BaseDataSourceTests` (abstract), `BaseDataSourceFailoverUrlsTests`, `CaseOptimiserDataSourceTests`, `PGPropertyTests`, `PGTimeTests`,
`PGTimestampTests`, `ParameterMetaDataTests`, the three `SimpleDataSource*Tests` and `WrapperTests`. Native: 2752 tests, 0 failed,
30 skipped by assumptions (+3: `testJndi`, see 2.3).

**Slice 4 — database metadata** (2026-11-17): `jdbc.PgDatabaseMetaData` ported 1:1 (was an 18-line skeleton) and wired into
`PgConnection.getMetaData` and `PgResultSet.isUpdateable`; the core `java.sql.DatabaseMetaData` shim completed to the JDK 17
interface; a partial `java.lang.StrictMath` shim (javalib has none). Audits pass. Enabled `BatchExecuteTests`,
`CleanupSavepointsWithFastpathTests`, `DatabaseMetaData{,Cache,HideUnprivilegedObjects,Properties,TransactionIsolation}Tests`,
`ResultSetMetaDataTests`, `ResultSetRefreshTests`, `ResultSetTests` (three `prepareCall` tests wait for the callable slice),
`SimpleJdbc42Tests`, `TypeCacheDLLStressTests`, `UpdateableResultTests`. Native: 3256 tests, 0 failed, 30 skipped by
assumptions, 7 ignored (pgjdbc's own `xtestLocking`, the six `prepareCall` runs).

**Slice 5 — callable statements, blobs and clobs** (2026-11-17): `jdbc.PgCallableStatement` ported 1:1 (was a 30-line abstract
skeleton) and wired into `PgConnection.prepareCall`; `PgBlob`, `PgClob`, `AbstractBlobClob` and `largeobject.*` checked 1:1
(fixes: `LargeObject` field/visibility, `LargeObjectManager` SQL text, empty `try` in `BlobInputStream`, non-local returns in
`CompositeQuery`). Core module: `javax.sql.rowset.serial.{SerialBlob,SerialClob,SerialException}` written from the Java SE API
spec (javalib has no `javax.sql.rowset`). Build: the Native test binary embeds test resources (`withEmbedResources`, for
`BlobTests`' `/test-file.xml`). Audits pass. Enabled `BlobTests`, `BlobTransactionTests`, `CallableStmtTests`,
`CustomizeDefaultFetchSizeTests`, `EscapeSyntaxCallModeTests`, `Jdbc3BlobTests`, `Jdbc3CallableStatementTests`,
`Jdbc42CallableStatementTests`, `ProcedureTransactionTests`, `RefCursorFetchTests` (1536 parameterized cases), `RefCursorTests`,
`TypesTests` and the three `prepareCall` tests in `ResultSetTests`. Native: 4916 tests, 0 failed in isolation, 29 skipped by
assumptions, 1 ignored (pgjdbc's own `xtestLocking`); `ConnectionTests.pGStreamSettings` failed once in a full run on macOS 27.2
(see TODO.md).

**Slice 6 — arrays and geometric types** (2026-11-17): the `docs/ARRAYS.md` design is implemented. On Scala Native, where reference
arrays carry no element type, `ArrayEncoding` infers the element class from the elements (least common superclass, with a
cycle guard). `PgPreparedStatement.setObjectArray` binds arrays with no element information as an untyped literal, and the
`setObject` path and `createArrayOf` send zero-element arrays as `{}`. The JVM path is unchanged (ISS-259 resolved).
`PGbox`/`PGline` were fixed and checked 1:1; `PGpoint`, `PGtokenizer`, `PgArray`, `PGobject`, `PGbytea` and `core.Utils`
(`java.lang.StringBuilder` in public signatures) were fixed after full audits. Core module: `java.awt.Point` (for
`PGpoint.setLocation`) and `java.util.EventObject`/`EventListener` (so that `PGObjectFactory` reaches the pooling classes
and links), written from the Java SE API spec. The Slice 3 review gaps are closed:
- full audits of `PGProperty` (fixes: NumberFormatException on a null int, 7 description strings, eager name map), `ExpressionProperties` and `URLCoder`;
- the test-side review: `testJndi` now runs on Native through `PGObjectFactory`.

Enabled `ArrayTests` (jdbc2 + jdbc4, 96 tests; `testSetObjectFromJavaArray` was missing and is now ported), `GeometricTests`,
`CompositeTests`, `StringTypeUnspecifiedArrayTests`, `PGObjectGetTests`, `PGObjectSetTests`, and pgjdbc's encoder unit tests
(`ArraysTest`, `AbstractArraysTest` plus 14 typed subclasses, `ByteaArraysTest`), ported to `org.postgresql.jdbc`, plus
`UUIDArrayTest`. New and not pgjdbc ports: `ArrayInferenceTests` (Native regression matrix from `docs/ARRAYS.md` section 5)
and `ArrayEncoderInferenceTests`. Their JVM expectations come from the probe output and have not been run on the JVM.
Native: 5385 tests, 0 failed, 26 skipped by assumptions, 1 ignored (pgjdbc's own `xtestLocking`).

**Slice 7 — small pickups: pooling and `SourceStreamIOException`** (2026-11-18): enables `PreparedStatementTests`,
`ConnectionPoolTests` and `PoolingDataSourceTests` (every test in them was `.ignore`d since the skeleton port).
`PGPooledConnection` replaces pgjdbc's `java.lang.reflect.Proxy` handlers (no `Proxy` on Scala Native) with hand-written
proxy classes that reproduce the `InvocationHandler` logic for every method of the JDK 23 interfaces, default methods
included: `ConnectionProxy` (`Connection` + `PGConnection`) and `StatementProxy`/`PreparedStatementProxy`/
`CallableStatementProxy` (+ `PGStatement`, `getConnection()` returns the pooled proxy), with the JVM proxy's exception
translation (`UndeclaredThrowableException` for checked exceptions a method does not declare). `PGPoolingDataSource` and
`SourceStreamIOException` brought to 1:1. Shims: `java.lang.reflect.UndeclaredThrowableException` (javalib's has no
constructors that take a cause), `java.io.ObjectInputStream` (throws, like the `ObjectOutputStream` stub; serialization
stays unemulated, so `ConnectionPoolTests.testSerializable` skips on Native with `TestUtil.NoJavaSerialization`),
`java.sql.ShardingKey`, and the JDK default-method bodies in the `java.sql.Connection`/`Statement` shims (ISS-275..277).
Audits pass for all three files. Full Native run: 5521 tests, 0 failed, 32 skipped.

**Slice 8 — COPY** (2026-11-18): enables `CopyTests`, `CopyLargeFileTests` and `PGCopyInputStreamTests` (all 25 tests were
`.ignore`d since the skeleton port; they passed on Native as soon as they were enabled). `PGCopyInputStream`,
`PGCopyOutputStream`, `CopyDualImpl`, `CopyInImpl` and `CopyOperationImpl` brought to 1:1 (constructor chaining,
`castNonNull`, visibility, Javadoc) and audited pass; the COPY paths of `QueryExecutorImpl` were audited against pgjdbc and
match. pgjdbc's `CopyBothResponseTest` was ported with the replication tests (2026-12-24). Full Native run: 5546 tests, 0 failed, 32 skipped.

**Slice 9 — SSL** (2026-11-18): TLS over OpenSSL as designed in `docs/SSL.md` (implementation notes in its section 10).
A memory-BIO `SSLSocket` (`internal/openssl/OpenSslSocket`) calls the Java trust and key managers from OpenSSL callbacks.
JDK-shaped shims cover `javax.net.ssl`, `java.security` (`KeyStore`, `KeyFactory`, keys, `AlgorithmParameters`),
`java.security.cert`, `javax.crypto` PBE, `javax.security.auth.{callback,x500}`, `java.net.IDN`, `javax.naming.ldap`
and ACL entry types. The 13 `ssl.*` files are ported 1:1 and audited pass (ISS-139..177 resolved; ISS-280..284 found
and fixed). Deviations: `System.console()` is reported unavailable (TODO.md) and JKS files are unreadable (PKCS#12
only). The test server now runs with `ssl=on` (pgjdbc's certificates, `docker/pg_hba.conf`, `docker/pg_ident.conf`, the
five SSL databases), so every suite connects over TLS by default. Enables `SslTests`, `SingleCertValidatingFactoryTests`,
`PEMKeyManagerTests`, `PKCS12KeyTests`, `PKCS12KeyManagerTests`, `LibPQFactoryHostNameTests`, `CommonNameVerifierTests`
(4924 tests, 1 skipped: it needs `DATASOURCE_SSL_CERT`). Test-side changes: `TestUtil.openDB(props)` honours
`test.url.*` and passes `sslpassword` as pgjdbc's TestUtil does; `SingleCertValidatingFactoryTests` resolves
certificates through `TestUtil.getSslTestCertPath`. Full Native run: 10511 tests, 0 failed, 33 skipped.

**Slice 10 — the remaining pgjdbc test classes** (2026-11-18): every pgjdbc test class outside the deferred areas
(replication, XA (done in Slice 11), XML, GSS, SSPI, OSGi; TODO.md) now has a Scala port, and all of them run on Native. New suites: core
parsers and utilities (`ParserTests`, `ReturningParserTests`, `CommandCompleteParser*`, `Oid*`, `AsciiStringInterner`,
`BigDecimalByteConverter*`, `IntSet`/`IntList`, `NumberParser`, `OSUtil`, `PGbytea`, `PGPropertyUtil`, `PGtokenizer`),
streams and helpers (`LazyCleaner`, `ReaderInputStream`, `PgBufferedOutputStream`, `ResourceLock`, `ObjectFactory`,
`ByteStreamWriter`, `ByteBufferByteStreamWriter`, `PgPassParser`, `PgServiceConfParser`), jdbc features
(`AdaptiveFetchCache`, `DeepBatchedInsertStatement`, `LargeObjectManager`, `NoColumnMetadataIssue1613`,
`ParameterInjection`, `ConnectionValid`, `BitField`, `UUIDArray`) and auth / connection (`Scram`, `PasswordUtil`,
`AuthenticationPlugin`, `HStore`, `MultiHostsConnection`, `SocksProxy`); the partial ports in `UtilTests` were
completed 1:1. Driver: `PasswordUtil.encodeScramSha256` re-ported on the ported ongres SCRAM (it still threw "delegated
to libpq"); `EscapedFunctions` closed (ISS-088/089; `getFunction` needs reflection, documented); test access without
reflection via `private[pkg]` fields (`AdaptiveFetchCache`, `GlobalHostStatusTracker`) and `.native` `NativeTestAccess`
objects. Test server: `hstore` in db `test`, and two hot standbys on 5433/5434 (`initdb/03-replicas.sh`, as pgjdbc's
`CREATE_REPLICAS=yes`; recreate with `docker compose up -d --force-recreate --renew-anon-volumes`). Platform findings
(2.3): javalib's `HashSet.containsAll`/`equals` throws `UndefinedBehaviorError`, and conservative stack scanning keeps
frame-local objects alive (both worked around in the tests, marked `// Scala Native:`). Full Native run: 11370 tests,
0 failed, 33 skipped, 3 ignored.

**Slice 11 — XA** (2026-11-20): `PGXAConnection` ported in full (it was a 67-line stub: start/end/prepare/commit/
rollback/recover, one-phase commit, the IDLE/ACTIVE/ENDED state machine, SQLState-to-XAException mapping);
`PGXADataSource`, `PGXADataSourceFactory`, `PGXAException`, `RecoveredXid` verified 1:1 (ISS-200..204, ISS-290).
`java.lang.reflect.Proxy` does not exist on Native, so `getConnection` returns a hand-written `ConnectionProxy` (same
pattern as `PGPooledConnection`, marked `// Scala Native:`). JDK shims: `javax.transaction.xa` constants made
compile-time `final val`s (ISS-292). `XADataSourceTests` ported (29/29). Test server: `max_prepared_transactions=64`
on the primary and both standbys, as pgjdbc's. The audit also found that the core `java.sql`/`javax.sql` shims are
not JDK-complete (ISS-291, ISS-293; TODO.md). Full Native run: 11399 tests, 0 failed, 33 skipped, 3 ignored.

**Next slices — ranked, not fixed.** After each slice, rerun `coverage.sc` (the greedy order uses the current
re-scale status) and recompute for every still-disabled suite the set of unported or failing files in its closure.
Because Slice 1 ports the engine files whole, most later slices are only a handful of files each
(for example batching: `jdbc.BatchResultHandler`, `core.v3.BatchedQuery`, `core.QueryWithReturningColumnsKey`). Pick the next slice by **tests enabled per file ported**, breaking ties
toward features users hit first. The expected shape (to be confirmed by the ranking):

| Likely slice | Core files | Example suites |
|---|---|---|
| Prepared statements and parameters | `PgPreparedStatement`, `PgParameterMetaData`, `TimestampUtils`, server-prepare paths in `QueryExecutorImpl` | `PreparedStatementTests`, `ServerPreparedStmtTests`, `GetXXXTests`, `TimestampTests` |
| Batching | batch paths in `PgStatement`/`QueryExecutorImpl`, `BatchedQuery` | `BatchExecuteTests`, `BatchFailureTests`, `BatchedInsertReWriteEnabledTests` |
| Cursors and fetch size | portal/fetch paths, `AdaptiveFetchCache` | `CursorFetchTests`, `AdaptiveFetchSizeTests`, `RefCursorFetchTests` |
| COPY | `CopyManager`, `CopyIn/Out` impls | `CopyTests`, `CopyLargeFileTests` |
| Arrays and types | `PgArray`, `ArrayEncoding/Decoding`; **read `docs/ARRAYS.md` first** (Scala Native erases reference-array element types; measured design for `setObject`/`createArrayOf`, ISS-259) | `ArrayTests`, `GeometricTests`, `IntervalTests` |
| Callable statements | `PgCallableStatement` | `CallableStmtTests`, `Jdbc3CallableStatementTests` |
| Metadata | `PgDatabaseMetaData` | `DatabaseMetaDataTests` and variants |
| SSL (**done, Slice 9**) | `ssl.*`, TLS shim over OpenSSL libssl; **read `docs/SSL.md` first** (memory-BIO `SSLSocket`, Java trust/key managers called from OpenSSL callbacks, JCA shims; decisions in its section 8, implementation notes in section 10) | `SslTests`, `LibPQFactoryHostNameTests`, `SingleCertValidatingFactoryTests`, `PEMKeyManagerTests`, `PKCS12Key*Tests`, `CommonNameVerifierTests` |
| Charsets | bundled `CharsetProvider` (2.3), `allowEncodingChanges` paths, `EncodingPredictor` | `ClientEncodingTests` |
| Data sources and pooling | `ds.*` | `BaseDataSourceTests`, `PoolingDataSourceTests` |
| XA (**done, Slice 11**) | `xa.*` | `XADataSourceTests` |
| Replication (**done**, 2026-12-24) | `replication.*`, `core.v3.replication.*` | the seven suites of `org.postgresql.replication` (all of pgjdbc's) |

**Last — explicit scope decisions.** `gss.*`, `sspi.*`, `osgi.*`, `translation.*`, `PgSQLXML`: decide what is
in scope per platform before porting, and record the decision in re-scale.

---

## Phase 6: Integration & Polish

### 6.1 Cross-platform test validation
- Run the full test suite on **JVM** (with pgjdbc jar) → all pass
- Run the full test suite on **Scala Native** (with our driver) → all pass
- Compare results for parity

### 6.2 CI/CD setup
- Add PostgreSQL service to GitHub Actions workflow
- Install whatever native libraries the platform shims need (e.g. OpenSSL), if any
- Run both JVM and Native test configurations

### 6.3 Publishing
- Configure sbt-ci-release for the new postgres module
- Artifact: `org.virtuslab::scala-native-pgjdbc::VERSION`

---

## Key Technical Decisions

| Decision | Choice | Rationale |
|----------|--------|-----------|
| Test framework | munit | Already used by the project, good Scala Native support |
| Wire protocol | pgjdbc's own v3 implementation, ported 1:1 (not libpq) | Behavioral fidelity by construction; benchmark showed libpq brings no speed advantage (see `scala-native-jdbc-postgres-bench`) |
| Platform gaps | Minimal native shims behind JDK-shaped APIs | Keeps ported pgjdbc code unchanged; candidates: OpenSSL for TLS + crypto |
| Progress tracking | re-scale (`.rescale/data/`: migration, audit, issues) | Queryable, git-versioned per-file state; replaces the `scripts/data` TSVs |
| URL format | `jdbc:postgresql://host:port/db` | Standard JDBC PostgreSQL URL format |
| Porting scope | Everything pgjdbc does | Direct port — protocol, COPY, LOBs, cursors, batching, SSL, arrays, callable statements, replication |
| Threading | pgjdbc's own locking, ported as-is | Scala Native supports multithreading |
| Binary encoding | pgjdbc's binary transfer, ported as-is | Same per-OID send/receive behavior as pgjdbc |

---

## Risk Mitigation

| Risk | Mitigation |
|------|------------|
| Missing JDK facilities (TLS, crypto, GSS, XML) | Native shims behind JDK-shaped APIs; verify javalib coverage before porting dependent classes |
| Socket/timeout semantics differ in Scala Native javalib | Exercise via `NetworkTimeoutTests`, `SocketTimeoutTests`, `ConnectTimeoutTests`, `StrangeProxyServer` |
| Type conversion bugs | Compare output against pgjdbc on JVM for every test; test both text and binary paths |
| Native decoding is ~2x slower than HotSpot | Profile after the protocol port; keep pgjdbc's byte-level fast paths (`NumberParser`, `ByteConverter`) |
| Thread safety | Keep pgjdbc's locking; test under concurrent access |
| Port drift / silent simplification | re-scale audit loop + `enforce shortcuts` / `compare --strict` before marking a file ported |

---

## Success Criteria

1. All ported munit tests pass on both JVM (via pgjdbc) and Scala Native (via our driver)
2. Basic CRUD operations work: SELECT, INSERT, UPDATE, DELETE
3. Transactions work: BEGIN, COMMIT, ROLLBACK, SAVEPOINT
4. PreparedStatement with parameters works for all types, in both text and binary format
5. ResultSet iteration and all getXXX methods work for supported types (text + binary decoding)
6. DatabaseMetaData returns correct table/column information
7. Driver is discoverable via `DriverManager.getConnection("jdbc:postgresql://...")`
8. COPY protocol works for bulk data transfer
9. Large objects (Blob) work via pgjdbc's fastpath-based `LargeObjectManager`
10. Server-side cursors and fetch size (portals) work as in pgjdbc
11. Batches are pipelined in a single round trip as in pgjdbc
12. Published as a Maven artifact (the SQLite and DuckDB drivers were dropped on 2026-12-02)
