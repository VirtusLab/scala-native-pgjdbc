# Upstream issues

Problems the pgjdbc port works around, or used to, that belong to other projects: Scala Native, Scala 3, munit,
scala-java-time, scala-java-locales and pgjdbc. Each open item says what is wrong, the evidence, where our workaround
lives and what to delete here once it is fixed. Section 10 lists local leftovers and deliberate hacks.

First written on 2026-11-18. Checked against the code and against Scala Native 0.5.14 on 2026-12-26: every Scala Native
reproducer was run again on macOS, except the two that need Linux (2.7, 2.9). The other projects' versions were last
compared with their latest releases on 2026-12-20.

## Reproducers

Every item has a standalone reproducer in `<id>/`. It is a scala-cli snippet, or a small sbt project for the build-tool
items, and it does not depend on anything in this repository. Each reproducer has:
- `repro.scala`: header comment with the title, the expected (JDK) behaviour and the actual behaviour;
- `repro.sh`: runs it, on the JVM as well where a comparison helps, and ends with
  `RESULT: REPRODUCED`, `RESULT: NOT REPRODUCED` or `RESULT: INCONCLUSIVE (...)`.

To run them all: `./run-all.sh`. To run some: `./run-all.sh sn-01 sjt`. The full log goes to `run-all.log`. Don't run
several at once: some start four builds themselves, and overloaded builds fail and report `INCONCLUSIVE`.

**Versions the reproducers use:** Scala 3.10.1, Scala Native 0.5.14, munit 1.3.7, scala-java-time 2.11.0,
scala-java-locales 1.6.0, sbt 1.13.2. The headers of fixed items describe Scala Native 0.5.12, where they were found.

**Versions this project uses:** Scala 3.3.9, Scala Native 0.5.14, munit 1.3.7, scala-java-time 2.7.0 and
scala-java-locales 1.5.4. The last two are the last releases built with Scala 3.3: scala-java-time 2.8.0 and later and
scala-java-locales 1.6.0 are built with Scala 3.9, so depending on them would move users off the 3.3 LTS line. Fixes in
their newer releases therefore don't help this project until it leaves 3.3.

**Status tags:** **[R]** reproduced; **[NR]** not reproduced, kept only so the claim isn't made again; **[S]** also
confirmed by reading the upstream source; **[F]** fixed in a released version (named in the item).

**Path prefixes:**

| Prefix | Directory |
|---|---|
| `core/` | `scala-native-jdbc/src/main/scala/` |
| `pg/` | `scala-native-jdbc-postgres/src/main/scala/` |
| `drv/` | `pg/org/postgresql/` |
| `shims/` | `scala-native-jdbc-test-shims/src/main/scala/` (linked by our tests only, never published) |
| `tests/` | `scala-native-jdbc-postgres-tests/src/test/scala/tests/` |
| `ptests/` | `scala-native-jdbc-postgres-tests/` |

### Results at a glance

| Id | Item | Project | Result | Upstream issue |
|---|---|---|---|---|
| [sn-01](sn-01-hashset-containsall/) | 1.1 `HashSet.containsAll`/`equals` crash | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5327](https://github.com/scala-native/scala-native/issues/5327): closed, fixed in 0.5.13 |
| [sn-02](sn-02-getenv-uppercase/) | 1.2 `getenv(name)` upper-cases | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5328](https://github.com/scala-native/scala-native/issues/5328): closed, fixed in 0.5.14 (#5395) |
| [sn-03](sn-03-utf8-malformed/) | 1.3 UTF-8 malformed lengths | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5329](https://github.com/scala-native/scala-native/issues/5329): closed, fixed in 0.5.14 (#5404) |
| [sn-04](sn-04-arrays-tostring-quadratic/) | 1.4 quadratic `Arrays.toString` | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5330](https://github.com/scala-native/scala-native/issues/5330): closed, fixed in 0.5.14 (#5390) |
| [sn-05](sn-05-phantomreference/) | 1.5 `PhantomReference` never enqueued | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5331](https://github.com/scala-native/scala-native/issues/5331): closed, fixed in 0.5.13 |
| [sn-06](sn-06-softreference/) | 1.6 `SoftReference` never cleared | SN javalib | NOT REPRODUCED (fixed in 0.5.13, Immix/Commix) | [#5332](https://github.com/scala-native/scala-native/issues/5332): closed, fixed in 0.5.13 |
| [sn-07](sn-07-weakreference-double-enqueue/) | 1.7 `WeakReference` enqueued twice | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5333](https://github.com/scala-native/scala-native/issues/5333): closed, fixed in 0.5.13 |
| [sn-08](sn-08-referencequeue-remove-zero/) | 1.8 `ReferenceQueue.remove(timeout)` hangs | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5334](https://github.com/scala-native/scala-native/issues/5334): closed, fixed in 0.5.13 |
| [sn-09](sn-09-date-gettime-clone/) | 1.9 `java.util.Date` | SN javalib | REPRODUCED (deprecated API only; the rest is fixed in 0.5.14) | [#5335](https://github.com/scala-native/scala-native/issues/5335): closed, fixed in 0.5.14 (#5382); [#2424](https://github.com/scala-native/scala-native/issues/2424) (deprecated API): open |
| [sn-10](sn-10-properties-getproperty-recursion/) | 2.1 `Properties` delegation | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5336](https://github.com/scala-native/scala-native/issues/5336): closed, fixed in 0.5.14 (#5392) |
| [sn-11](sn-11-reflect-exceptions-ctors/) | 2.2 reflect exception constructors | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5337](https://github.com/scala-native/scala-native/issues/5337): closed, fixed in 0.5.13 |
| [sn-12](sn-12-resourcebundle-getbundle/) | 2.3 `ResourceBundle.getBundle` | SN javalib | REPRODUCED | [#5338](https://github.com/scala-native/scala-native/issues/5338): open |
| [sn-13](sn-13-classloader-getresources/) | 2.4 `ClassLoader.getResource(s)` | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5339](https://github.com/scala-native/scala-native/issues/5339): closed, fixed in 0.5.14 (#5408) |
| [sn-14](sn-14-formatter-date-conversions/) | 2.5 `Formatter` `%t` | SN javalib | REPRODUCED | [#989](https://github.com/scala-native/scala-native/issues/989) (existing): open |
| [sn-15](sn-15-aclentry-empty/) | 2.6 empty `AclEntry` | SN javalib | NOT REPRODUCED (fixed in 0.5.14) | [#5340](https://github.com/scala-native/scala-native/issues/5340): closed, fixed in 0.5.14 (#5410) |
| [sn-16](sn-16-missing-jdk-classes/) | 3 missing JDK classes (98 of 111 references) | SN javalib | REPRODUCED | [#5326](https://github.com/scala-native/scala-native/issues/5326): open |
| [sn-17](sn-17-class-assubclass/) | 4.1 `Class.asSubclass` | SN nativelib | NOT REPRODUCED (fixed in 0.5.14) | [#5341](https://github.com/scala-native/scala-native/issues/5341): closed, fixed in 0.5.14 (#5406) |
| [sn-18](sn-18-array-class-names/) | 4.2 array component types and names | SN nativelib | REPRODUCED | [#4845](https://github.com/scala-native/scala-native/issues/4845) (existing): open |
| [sn-19](sn-19-no-member-reflection/) | 4.3 no member reflection (by design) | SN nativelib | REPRODUCED (field updaters work since 0.5.13) | not filed (by design) |
| [sn-20](sn-20-reflective-instantiation-incremental/) | 4.6b lost reflective registration | SN + scalac | REPRODUCED (JDK-named root only) | [#5342](https://github.com/scala-native/scala-native/issues/5342): closed, won't fix (known limitation) |
| [sn-21](sn-21-test-runner-output/) | 4.5 test output hidden from sbtn | SN test runner | NOT REPRODUCED (fixed in 0.5.13) | [#5343](https://github.com/scala-native/scala-native/issues/5343): closed, fixed in 0.5.13 |
| [sn-22](sn-22-typecheck-jdk-link-javalib/) | 4.6 JDK type-check vs javalib link | SN toolchain | NOT REPRODUCED (now a link error, fixed in 0.5.13) | [#5325](https://github.com/scala-native/scala-native/issues/5325): closed, fixed in 0.5.13 |
| [sn-23](sn-23-long-to-ptr/) | 4.7 `Long` to `Ptr` conversion | SN nativelib | NOT REPRODUCED (public API exists) | not filed (fixed) |
| [sn-24](sn-24-linker-accepts-missing-method/) | 4.8 linker accepts missing instance methods | SN toolchain | NOT REPRODUCED (fixed in 0.5.13) | [#5324](https://github.com/scala-native/scala-native/issues/5324): closed, fixed in 0.5.13 |
| [sn-25](sn-25-socket-buffer-size-linux/) | 2.7 socket buffer sizes doubled on Linux | SN javalib | REPRODUCED (0.5.14, Linux only) | [#5826](https://github.com/scala-native/scala-native/issues/5826): open |
| [sn-26](sn-26-throwable-null-cause/) | 2.8 null constructor cause counts as unset | SN javalib | REPRODUCED | not filed |
| [sn-27](sn-27-socket-timeout-granularity-linux/) | 2.9 socket read timeouts rounded to kernel ticks on Linux | SN javalib | REPRODUCED (0.5.13, Linux only; not rerun on 0.5.14) | not filed |
| [sc-01](sc-01-macro-incremental/) | 5.1 macro incremental compile | Scala 3 / zinc | NOT REPRODUCED |  |
| [sc-02](sc-02-declaredfields-tasty-object/) | 5.2 `declaredFields` empty | Scala 3 | REPRODUCED (3.10.1 and 3.3.4) | not filed |
| [mu-01](mu-01-munit-trims-equals-frames/) | 6.1 trimmed `equals` frames | munit | REPRODUCED (1.3.7) | not filed |
| [sjt-01](sjt-01-timezone/) | 7.1 `TimeZone` | scala-java-time | REPRODUCED (default zone fixed in 2.11.0) | not filed |
| [sjl-01](sjl-01-text-formats/) | 8.1 `java.text` formats | scala-java-locales | REPRODUCED | not filed |
| [sjl-02](sjl-02-normalizer/) | 8.2 `Normalizer` | scala-java-locales | REPRODUCED | not filed |
| [pg-01](pg-01-leakhandle-field-dropped/) | 9.1 `leakHandle` dropped | pgjdbc / scalac | REPRODUCED (JVM and Native; unchanged in pgjdbc 42.7.15) | not filed |

---

## Status

- **Fixed in Scala Native 0.5.13:** 1.1, 1.5, 1.6, 1.7, 1.8, 2.2, 4.5, 4.6, 4.8 and the field updaters of 4.3.
- **Fixed in Scala Native 0.5.14:** 1.2, 1.3, 1.4, 1.9 (except the deprecated API), 2.1, 2.4, 2.6 and 4.1, and 13 of the
  missing references of section 3.
- **Workarounds that can go:** the `clone` overrides of 1.9, the field updaters of 4.3 and the `parseInt` helper of
  section 3. All the others were removed with the fixes.
- **Closed as a known limitation:** 4.6b.
- **Open, filed:** [#5326](https://github.com/scala-native/scala-native/issues/5326) (section 3),
  [#5338](https://github.com/scala-native/scala-native/issues/5338) (2.3),
  [#5826](https://github.com/scala-native/scala-native/issues/5826) (2.7), and three that existed before:
  [#989](https://github.com/scala-native/scala-native/issues/989) (2.5),
  [#4845](https://github.com/scala-native/scala-native/issues/4845) (4.2) and
  [#2424](https://github.com/scala-native/scala-native/issues/2424) (1.9).
- **Open, not filed:** 2.8, 2.9, 4.9, and everything for the other projects (sections 5 to 9). None of those projects had
  a release that fixes its item on 2026-12-20.

## 1. Scala Native javalib: bugs

### 1.1 `HashSet.containsAll` and `equals` threw `UndefinedBehaviorError` [F]

Fixed in 0.5.13 ([#5327](https://github.com/scala-native/scala-native/issues/5327), [#5312](https://github.com/scala-native/scala-native/pull/5312)). `MultiHostsConnectionTests` compares sets again, as pgjdbc does.

### 1.2 `System.getenv(name)` upper-cased the name on Unix [F]

Fixed in 0.5.14 ([#5328](https://github.com/scala-native/scala-native/issues/5328), [#5395](https://github.com/scala-native/scala-native/pull/5395)), so `SingleCertValidatingFactory`'s `env:<name>` now works with lower-case names.

- **Side effect of the fix:** `getenv(name)` no longer reads the map `getenv()` returns. It scans a separate byte
  snapshot of `environ` (`EnvVars.rawUnixEntries`). The JDK serves both from one map, and system-stubs, which pgjdbc's
  `PgPassParserTest` and `PgServiceConfParserTest` use, edits that map. A Scala Native maintainer agreed (2026-12-22)
  that one map should serve both again; not filed yet.
- We don't depend on it: the driver's environment readers take an `Environment` argument in an overload
  (`pg/org/virtuslab/jdbc/postgres/internal/Environment.scala`), and the Native tests pass one instead of changing the
  process environment. Only the JVM tests, which run real pgjdbc, still edit the JDK's map.

### 1.3 UTF-8 decoder: wrong malformed-input length for a truncated 3- or 4-byte sequence [F]

Fixed in 0.5.14 ([#5329](https://github.com/scala-native/scala-native/issues/5329), [#5404](https://github.com/scala-native/scala-native/pull/5404)). Our copy of the decoder is deleted; `Utf8ShimTest` now tests javalib's.

### 1.4 `Arrays.toString` took quadratic time [F]

Fixed in 0.5.14 ([#5330](https://github.com/scala-native/scala-native/issues/5330), [#5390](https://github.com/scala-native/scala-native/pull/5390)). Our copy of `Arrays` is deleted; `ArraysShimTest` now tests javalib's.

### 1.5 `PhantomReference` was never enqueued [F]

Fixed in 0.5.13 ([#5331](https://github.com/scala-native/scala-native/issues/5331), [#5368](https://github.com/scala-native/scala-native/pull/5368)) for Immix and Commix. The driver uses `PhantomReference` again.

### 1.6 `SoftReference` was a strong reference [F]

Fixed in 0.5.13 ([#5332](https://github.com/scala-native/scala-native/issues/5332), [#5368](https://github.com/scala-native/scala-native/pull/5368)) for Immix and Commix; under Boehm soft references stay strong.
`AsciiStringInterner` uses `SoftReference` again.

### 1.7 A `WeakReference` could be enqueued more than once [F]

Fixed in 0.5.13 ([#5333](https://github.com/scala-native/scala-native/issues/5333), [#5368](https://github.com/scala-native/scala-native/pull/5368)). The driver's guard (`CleanupReference`) is deleted.

### 1.8 `ReferenceQueue.remove(timeout)` hung forever [F]

Fixed in 0.5.13 ([#5334](https://github.com/scala-native/scala-native/issues/5334), [#5366](https://github.com/scala-native/scala-native/pull/5366)). `LazyCleanerImpl` calls `queue.remove(timeout)` again.

### 1.9 `java.util.Date`: the deprecated API is missing [R][S]

- **Status (2026-12-26):** open, [#2424](https://github.com/scala-native/scala-native/issues/2424). The rest of this item, comparison methods that bypassed `getTime` and a
  `clone` that lost the class, is fixed in 0.5.14 ([#5335](https://github.com/scala-native/scala-native/issues/5335), [#5382](https://github.com/scala-native/scala-native/pull/5382)).
- **Repro:** [`sn-09-date-gettime-clone`](sn-09-date-gettime-clone/). Its `deprecated/` part checks 22 deprecated members,
  and none links. They include `Date(int, int, int)`, `getYear`, `getTimezoneOffset` and `toLocaleString`.
- **Workaround:** `core/java/sql/SqlDateTimeSupport.scala` implements the accessors, and `core/java/sql/Date.scala`,
  `Time.scala` and `Timestamp.scala` override them.
- **Left over from the fixed part:** the `clone` overrides in those three files and their comments ("javalib's
  `java.util.Date.clone` returns a plain `java.util.Date`"), and `Timestamp` keeping its milliseconds in the parent
  because the parent bypassed `getTime`.
- **Removal:** delete the `clone` overrides of `Date` and `Time` now; call `super` from the accessors once they exist.

---

## 2. Scala Native javalib: divergences from the JDK

### 2.1 `Properties`: inverted `getProperty` delegation, overridable `get`, `defaults` was a `val` [F]

Fixed in 0.5.14 ([#5336](https://github.com/scala-native/scala-native/issues/5336), [#5392](https://github.com/scala-native/scala-native/pull/5392)). `ExpressionProperties` calls `super.getProperty(key)` again.

### 2.2 `InvocationTargetException` and `UndeclaredThrowableException` had no constructors or accessors [F]

Fixed in 0.5.13 ([#5337](https://github.com/scala-native/scala-native/issues/5337), [#5089](https://github.com/scala-native/scala-native/pull/5089)). Our copies are deleted.

### 2.3 `ResourceBundle.getBundle` is missing [R][S]

- **Status:** [#5338](https://github.com/scala-native/scala-native/issues/5338) open; still reproduces on 0.5.14 (2026-12-26).

- **Repro:** [`sn-12-resourcebundle-getbundle`](sn-12-resourcebundle-getbundle/). All three
  `getBundle` overloads fail to link. `exists/` shows that `MissingResourceException` and a hand-made
  `ResourceBundle` subclass work.
- **Evidence:** the companion's `getBundle` overloads in `java/util/ResourceBundle.scala` are commented out.
- **Workaround (since 2026-12-21):** no shadow class (a shadow of a javalib class loses to javalib in users'
  builds, see 4.9). `drv/util/GT.scala` has no bundle, so messages stay untranslated; `java.util.logging`
  (`core/java/util/logging/ResourceBundles.scala`) throws `MissingResourceException` for every bundle name.
- **Removal:** call `ResourceBundle.getBundle` again in `GT` and `ResourceBundles` once it exists upstream.

### 2.4 `ClassLoader` had only `getResourceAsStream` [F]

Fixed in 0.5.14 ([#5339](https://github.com/scala-native/scala-native/issues/5339), [#5408](https://github.com/scala-native/scala-native/pull/5408)). `Driver` loads `org/postgresql/driverconfig.properties` through
`cl.getResources` again.

### 2.5 `java.util.Formatter` has no date/time conversions (`%t`, `%T`) [R][S]

- **Status:** tracked by [#989](https://github.com/scala-native/scala-native/issues/989) (open since 2018, not filed by us); still reproduces on 0.5.14 (2026-12-26).

- **Repro:** [`sn-14-formatter-date-conversions`](sn-14-formatter-date-conversions/).
  `String.format("%tY", ...)`, `%tm` and `%tF` throw `UnknownFormatConversionException: Conversion = 't'`.
- **Evidence:** `java/util/FormatterImpl.scala:259-442` handles only `b h s c d o x e f g a`.
- **Workaround:** `core/java/util/logging/SimpleFormatter.scala` onward (`LogFormat`).
- **Removal:** drop `LogFormat` and use `String.format`.

### 2.6 `AclEntry` was an empty class [F]

Fixed in 0.5.14 ([#5340](https://github.com/scala-native/scala-native/issues/5340), [#5410](https://github.com/scala-native/scala-native/pull/5410)). Our copies are deleted.

### 2.7 `Socket.getReceiveBufferSize`/`getSendBufferSize` return twice the set value on Linux [R][S]

- **Status (2026-12-21):** filed as [#5826](https://github.com/scala-native/scala-native/issues/5826); reproduced on 0.5.14 (Linux 6.8 aarch64, in Docker; the JVM in the same container reads back the set values). `ConnectionTests.pGStreamSettings` is marked expected to fail on Scala Native on Linux until the fix is released.

- **Found:** 2026-11-26, first Linux run of the Native suite (Arch x86_64). `tests/ConnectionTests.scala`
  `pGStreamSettings` fails: `getReceiveBufferSize()` returns 8192 after pgjdbc's `PGStream` sets 2048.
- **Repro:** [`sn-25-socket-buffer-size-linux`](sn-25-socket-buffer-size-linux/). On a connected
  socket, `setReceiveBufferSize(8192)`/`setSendBufferSize(8192)` read back as 16384 on Native and 8192 on the JVM
  (65536 reads back as 131072). macOS doesn't double the values, so both platforms agree there.
- **Evidence:** Linux stores twice the requested `SO_RCVBUF`/`SO_SNDBUF` (socket(7)), and the JDK halves what
  `getsockopt` returns on Linux so the option reads back as set. javalib
  `java/net/AbstractPlainSocketImpl.scala:431-480` (`getOption`) returns the raw `getsockopt` value.
- **Workaround:** none in the driver.
- **Removal:** drop the `fail` marker from `pGStreamSettings` once javalib halves the value on Linux.

### 2.8 A null cause passed to a constructor counts as "not set", so a later `initCause` succeeds [R][S]

- **Status (2026-12-26):** not filed; still reproduces on 0.5.14.
- **Found:** 2026-11-26, porting the `java.sql` exception constructors (ISS-293).
- **Repro:** [`sn-26-throwable-null-cause`](sn-26-throwable-null-cause/).
  - `new Exception("m", null).initCause(x)` throws `IllegalStateException` on the JVM, and succeeds on Native.
  - The same holds for `new Exception(null: Throwable)` and `new RuntimeException("m", null)`.
  - With a non-null constructor cause both platforms throw.
- **Evidence:** javalib `java/lang/Throwables.scala:5-11` keeps the cause in `private var e`, with `null` doubling
  as "not set"; `initCause` (`:75-95`) throws only `if (e != null)`. The JDK marks "not set" with `cause == this`,
  and every constructor with a cause parameter sets the cause, even to null.
- **Workaround:** none possible in a subclass. `core/java/sql/SQLException.scala` and its subclasses fix the cause
  exactly where the JDK does, which is observable only for a non-null cause. `scala-native-jdbc-postgres/src/test/scala/JdbcApiShimTest.scala`
  uses non-null causes for these assertions and explains why in a `// Scala Native:` comment.
- **Removal:** use null causes in that test again.

### 2.9 Socket read timeouts are rounded up to whole kernel ticks on Linux [R][S]

- **Status (2026-12-26):** not filed. The reproducer was last run on 0.5.13, but the Linux benchmarks on 0.5.14 still show
  `Notify` 5.5–6× slower than the JVM.
- **Found:** 2026-12-06, first full benchmark run on Linux (Ryzen 7 5800X3D, Arch, `CONFIG_HZ=300`).
  `Notify` takes 6.8 ms per call against pgjdbc's 1.2 ms on the JVM; on macOS the two were within 1.2–1.4×.
  - Cause: after each notification, pgjdbc's `PGStream.hasMessagePending` polls once more with `setSoTimeout(1)`,
    and that one timed-out read takes 6.7 ms on Native.
- **Repro:** [`sn-27-socket-timeout-granularity-linux`](sn-27-socket-timeout-granularity-linux/).
  On a connected socket whose peer never writes, the median timed-out read is:

  | `setSoTimeout` | JVM (Linux) | Native (Linux, HZ=300) | Native (macOS) |
  |---|---|---|---|
  | 1 ms | 1.07 ms | 6.67 ms (2 ticks) | 1.38 ms |
  | 10 ms | 10.07 ms | 16.66 ms (5 ticks) | 11.34 ms |

- **Evidence:** javalib `java/net/AbstractPlainSocketImpl.scala`:
  - `setOption` (`:531-545`, `:554`) turns `SO_TIMEOUT` into `setsockopt(SO_RCVTIMEO)` with a `timeval`;
  - `read` (`:365-395`) calls a blocking `recv` and maps `EAGAIN`/`EWOULDBLOCK` to `SocketTimeoutException` (`:387`).
  - Linux converts `SO_RCVTIMEO` to jiffies, rounding up, and the wait ends on a tick boundary, so the timeout is
    one to two ticks longer than asked. The JDK stores the timeout and waits with `poll()`, which keeps
    millisecond precision.
  - `UnixPlainSocketImpl` already uses `poll` for connect and accept timeouts (`:102`, `:186`).
  - Side cost: every `setSoTimeout` is a `setsockopt` system call. `hasMessagePending` makes two per check; the JDK
    makes none.
- **Suggested fix:** keep the socket's `SO_RCVTIMEO` unset and, when a timeout is set, `poll` for `POLLIN` with the
  remaining time before `recv`, as connect and accept do.
- **Workaround:** none. Per the project's rule, the driver keeps pgjdbc's code rather than working around a
  runtime issue.
- **Removal:** nothing to delete; `Notify` should drop to about pgjdbc's time on Linux.

---

## 3. Scala Native javalib: missing classes and members [R][S]

- **Status (2026-12-26):** the gaps not tracked elsewhere are [#5326](https://github.com/scala-native/scala-native/issues/5326), open. Others are tracked by [#4223](https://github.com/scala-native/scala-native/issues/4223) (`StrictMath`), [#987](https://github.com/scala-native/scala-native/issues/987) (`Calendar`), [#4852](https://github.com/scala-native/scala-native/issues/4852) (object streams) and [#4932](https://github.com/scala-native/scala-native/issues/4932).

- **Repro:** [`sn-16-missing-jdk-classes`](sn-16-missing-jdk-classes/). It checks 111 references, one per line, linking them
  together and then individually for anything the combined link didn't report. On 0.5.14, 98 are missing.
- **Added by 0.5.14:** `Timer`, `TimerTask`, `EventObject`, `EventListener`, `java.net.URL` (with `URI.toURL` and
  `File.toURL`), `System.console` and `Console`, `System.setProperties`, `Runtime.maxMemory`, and `Integer.parseInt` and
  `Long.parseLong` on a `CharSequence` range. Our shims of them are deleted, except the helper
  `SqlDateTimeSupport.parseInt`, which can now call `Integer.parseInt(s, begin, end, 10)`.
- Each class below has a local shim; remove the shim when upstream adds the class. Classes outside
  `java.base`/`java.logging` (java.sql, javax.naming, javax.transaction, XML, AWT) are probably out of scope
  upstream and are listed only for completeness.

**`java.lang`:**
- `StrictMath`. The partial shim is `core/java/lang/StrictMath.scala`.
- `SecurityManager`, and in `java.security` `AccessController` and `PrivilegedExceptionAction`. These are
  deprecated in the JDK, so they are low priority; the workarounds are in `drv/Driver.scala` and
  `drv/jdbc/PgConnection.scala`.
- `java.security.Permission` and `BasicPermission` (found 2026-11-26, ISS-293). Without them `java.sql.SQLPermission`
  can't be shimmed, so code that references it doesn't link on Native (`TODO.md`). The driver keeps its two
  permissions by name in `drv/jdbc/PgConnection.scala`. Not in the `sn-16` reproducer.

**`java.util`:** `Calendar` and `GregorianCalendar`. Shim: `core/java/util/Calendar.scala`.

**`java.util.logging`** (module `java.logging`): the whole package, including `Logger`, `Level`, `LogManager`,
`Handler`, `StreamHandler`, `ConsoleHandler`, `Formatter`, `SimpleFormatter`, `LogRecord`, `Filter` and
`ErrorManager`. Shims: `core/java/util/logging/`.

**`java.io`:** `ObjectInputStream` and `ObjectOutputStream`. The shims throw; serialization is deliberately not
emulated.

**`java.net`:** `IDN`. Shim: `pg/java/net/IDN.scala`.

**`java.text`:** `MessageFormat`, which scala-java-locales lacks as well.
- Shim: `core/java/text/MessageFormat.scala`. It substitutes `{n}` with `toString`, so numbers of 1000 or more
  lose locale grouping (`12345` here, `12,345` on the JDK).

**`java.security`** (javalib has only `AccessControlException`, `GeneralSecurityException`,
`NoSuchAlgorithmException` and `Principal`). Shims in `pg/java/security/**`:
- `java.security`: `AlgorithmParameters`, `DigestException`, `InvalidAlgorithmParameterException`,
  `InvalidKeyException`, `InvalidParameterException`, `Key`, `KeyException`, `KeyFactory`,
  `KeyManagementException`, `KeyStore`, `KeyStoreException`, `MessageDigest`, `MessageDigestSpi`,
  `NoSuchProviderException`, `PrivateKey`, `ProviderException`, `PublicKey`, `SecureRandom`,
  `SignatureException`, `UnrecoverableEntryException`, `UnrecoverableKeyException`;
- `java.security.cert`: `Certificate`, `CertificateEncodingException`, `CertificateException`,
  `CertificateExpiredException`, `CertificateFactory`, `CertificateNotYetValidException`,
  `CertificateParsingException`, `CertPath`, `CertPathValidatorException`, `PKIXReason`, `X509Certificate`,
  `X509Extension`;
- `java.security.spec`: `AlgorithmParameterSpec`, `EncodedKeySpec`, `InvalidKeySpecException`, `KeySpec`,
  `PKCS8EncodedKeySpec`, `X509EncodedKeySpec`.

**`javax.crypto`:** `Cipher`, `Mac`, `SecretKey`, `SecretKeyFactory`, `EncryptedPrivateKeyInfo`,
`BadPaddingException`, `IllegalBlockSizeException`, `NoSuchPaddingException`, `ShortBufferException`,
`interfaces.PBEKey`, `spec.PBEKeySpec`, `spec.SecretKeySpec`. Shims in `pg/javax/crypto/**`, backed by OpenSSL.

**JSSE:** `javax.net.SocketFactory` and all of `javax.net.ssl`: `HostnameVerifier`, `KeyManager`,
`KeyManagerFactory`, `ManagerFactoryParameters`, `SSLContext`, `SSLException`, `SSLHandshakeException`,
`SSLKeyException`, `SSLParameters`, `SSLPeerUnverifiedException`, `SSLProtocolException`, `SSLSession`,
`SSLSocket`, `SSLSocketFactory`, `TrustManager`, `TrustManagerFactory`, `X509KeyManager`, `X509TrustManager`.
Shims in `pg/javax/net/**`, backed by OpenSSL (docs/SSL.md).

**`javax.security.auth`:** `Destroyable`, `DestroyFailedException`, `x500.X500Principal`,
`callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}`.

**Probably out of scope upstream (not in `java.base`):**
- `java.sql.*` and `javax.sql.*` (the core module, plus `rowset.serial.*`);
- `javax.naming.*` (including `ldap.{LdapName, Rdn}`);
- `javax.transaction.xa.*`;
- `javax.xml.transform.*` and `org.w3c.dom.Node` (stubs);
- `java.awt.Point`.

---

## 4. Scala Native nativelib, toolchain and test runner

### 4.1 No `Class.asSubclass` [F]

Fixed in 0.5.14 ([#5341](https://github.com/scala-native/scala-native/issues/5341), [#5406](https://github.com/scala-native/scala-native/pull/5406)). The driver calls `asSubclass` directly.

### 4.2 Arrays: reference arrays carry no component type, and `getName` is not JVM-style [R][S]

- **Status:** tracked by [#4845](https://github.com/scala-native/scala-native/issues/4845) (open, not filed by us); still reproduces on 0.5.14 (2026-12-26).

This is a known design limitation, listed so it can be raised.

- **Repro:** [`sn-18-array-class-names`](sn-18-array-class-names/).
  - `Array[String]` reports component type `Object`.
  - `Array[Byte].getName` is `scala.scalanative.runtime.ByteArray`, not `[B`.
  - `Array[String].getName` is `...ObjectArray`.
  - `classOf[Array[String]] eq classOf[Array[Object]]` is true.
  - `Array[Byte].getComponentType` is correct.
- **Evidence:** `runtime/Class.scala:41-55`.
- **Workaround:**
  - `drv/jdbc/ArrayEncoding.scala` (element-type inference), and its uses in `drv/jdbc/PgPreparedStatement.scala` and
    `PgConnection.scala` (`createArrayOf`);
  - test gates `TestUtil.referenceArrayTypesErased` and `PlatformTestAccess.jvmClassName`;
  - the proposal in `docs/ARRAYS.md` section 9.
- **Cheap separate fix:** JVM names for the 8 primitive array classes.

### 4.3 No reflection on fields, constructors or methods, no dynamic proxies [R][S]

- **Status (2026-12-26):** by design, so not filed; still reproduces on 0.5.14. A feature request for
  compile-time-registered constructors could make sense.
- **Fixed part:** `Atomic*FieldUpdater` exists since 0.5.13 ([#5037](https://github.com/scala-native/scala-native/pull/5037)).
  `drv/jdbc/PgStatement.scala` and `drv/core/QueryExecutorCloseAction.scala` still use `AtomicReference` and
  `AtomicInteger` fields instead, and could go back to pgjdbc's code.
- **Repro:** [`sn-19-no-member-reflection`](sn-19-no-member-reflection/): `Class.getConstructor`, `getDeclaredField` and
  `Proxy.newProxyInstance` don't link.
- **Workarounds (driver):**
  - by-name instantiation through Scala Native's reflective-instantiation registry: `drv/util/ObjectFactory.scala`,
    `drv/util/ClassUtils.scala`, `drv/jdbc/PgConnection.scala`, `drv/core/v3/ConnectionFactoryImpl.scala`;
  - hand-written lists instead of `getFields`/`getMethods`: `drv/core/Oid.scala`, `drv/jdbc/EscapedFunctions2.scala`
    (used by `drv/core/Parser.scala`), `drv/jdbc/EscapedFunctions.scala`;
  - hand-written proxies: `drv/ds/PGPooledConnection.scala`, `drv/xa/PGXAConnection.scala`;
  - no access to `TimeZone.defaultTimeZone`: `drv/jdbc/TimestampUtils.scala`.
- **Workarounds (tests):** fields widened to `private[pkg]` (section 10), the `*TestAccess` objects, and the
  `PublicIntConstants` and `BeanIntrospection` macros.

### 4.4 (merged into 4.6b)

### 4.5 Test output bypassed sbt logging, so the sbt thin client showed none of it [F]

Fixed in 0.5.13 ([#5343](https://github.com/scala-native/scala-native/issues/5343), [#5042](https://github.com/scala-native/scala-native/pull/5042)).

### 4.6 Code type-checks against the JDK but links against javalib [F]

- **Fixed in 0.5.13** ([#5325](https://github.com/scala-native/scala-native/issues/5325), [#5371](https://github.com/scala-native/scala-native/pull/5371)): an override of a JDK-only member no longer hijacks dispatch; a call the
  allocated class cannot answer is a link error.
- **Unchanged:** scalac still type-checks `java.*` against the JDK. So a missing member shows up only at link time, and
  `Calendar` and `GregorianCalendar` must share one file (`core/java/util/Calendar.scala`), or an incremental build
  type-checks one of them against the JDK's version of the other.

**4.6b. Consequence: reflective-instantiation registration lost on incremental compile** (formerly 4.4). Closed as a
known limitation ([#5342](https://github.com/scala-native/scala-native/issues/5342)); still reproduces on 0.5.14 (2026-12-26). The maintainers suggest putting
`@EnableReflectiveInstantiation` on a trait with a non-JDK name.

Repro: [`sn-20-reflective-instantiation-incremental`](sn-20-reflective-instantiation-incremental/),
an sbt build with projects `plain` and `shadow`.
- The `plain` variant (annotated root `example.Base`) survives an incremental rebuild that changes only
  `Sub.scala`.
- The `shadow` variant, whose annotated root is the project's own `javax.net.SocketFactory`, loses
  `registerInstantiatableClass` in `Sub.nir` and is not found by `Reflect.lookupInstantiatableClass`.
- In the incremental run, scalac resolves `javax.net.SocketFactory` from the JDK, which has no annotation.
  The proof: a shadow lacking the JDK's abstract `createSocket` overloads makes the incremental compile demand
  the JDK's members.
- **Workaround:** the annotation is repeated on `drv/ssl/WrappedFactory.scala`,
  `drv/ssl/DbKeyStoreSocketFactory.scala` and `pg/javax/net/ssl/SSLSocketFactory.scala`.
  `tests/ObjectFactoryTests.scala` `BadObject` extends `PGobject` for the same reason.

### 4.7 ~~No public `Long` to `Ptr` conversion~~ [NR]

- **Repro:** [`sn-23-long-to-ptr`](sn-23-long-to-ptr/). The public API exists in 0.5.12:
  `id.toSize.toPtr[Byte]` and `ptr.toLong`, from `scala.scalanative.unsafe.*`.
  - Caveat: id 0 arrives as a `null` `Ptr`, and `null.toLong` throws `NullPointerException`.
- **Not an upstream issue.** Local cleanup: `drv/internal/openssl/OpenSslSocket.scala` can
  replace its internal `Intrinsics.castLongToRawPtr` and `castRawPtrToLong` calls with this API.

### 4.8 The linker accepted some missing instance methods and failed at run time [F]

Fixed in 0.5.13 ([#5324](https://github.com/scala-native/scala-native/issues/5324), [#5371](https://github.com/scala-native/scala-native/pull/5371)): a missing member is now a link error.

### 4.9 The linker silently takes the first definition of a class that is on the classpath twice [R]

- **Status (2026-12-21):** not filed. Found while linking an application against the published jars.
- **What happens:** `ClassLoader.FromDisk.load` (tools, 0.5.14) loads a class from the first classpath entry that
  has it, without a warning. The JVM does the same, but on Scala Native libraries routinely define `java.*`
  classes (javalib, scala-java-time, scala-java-locales and, until 2026-12-21, this project), so two definitions of
  one JDK class are common, and which one links depends on how the user's build orders dependencies.
- **What it broke here:**
  - In users' builds (sbt and scala-cli) javalib comes before library jars, so our shadows of javalib classes
    (`ResourceBundle`, `Arrays`, `Timer`, `URL`, the UTF-8 charset, `AclEntry`, ...) lost to javalib's, and the
    link failed on `ResourceBundle.getBundle` (2.3).
  - Our `TimeZone`, `SimpleTimeZone`, `Format`, `DateFormat`, `SimpleDateFormat` and `Normalizer` won over
    scala-java-time's and scala-java-locales' only while those came in through us. An application that declared
    scala-java-time first got its `TimeZone` and failed to link on `TimeZone.getDSTSavings` (7.1).
- **Workaround:** the published jars define no class that javalib, scala-java-time or scala-java-locales also
  define. Behaviour we need beyond theirs lives in our own packages (`core/org/virtuslab/jdbc/internal/TimeZones.scala`
  and `RulesTimeZone.scala`, `pg/org/virtuslab/jdbc/postgres/internal/Normalizer.scala`). The JDK-accurate copies
  our tests need are in `shims/`, an internal dependency of the test projects, which puts them before the library
  jars. `downstream-check/` links an application with scala-java-time and scala-java-locales declared first; CI runs it.
- **Request for upstream:** a linker warning (or error) when two classpath entries define the same class.

---

## 5. Scala 3 compiler

### 5.1 ~~Incremental compilation misses changes to a macro's implementation~~ [NR]

- **Repro:** [`sc-01-macro-incremental`](sc-01-macro-incremental/). On Scala 3.10.1 and 3.3.4,
  after the constant in a macro implementation changes, zinc recompiles the macro file and then the call site,
  which prints the new value. A variant where the macro lists a type's members while the type gains a member was
  recompiled correctly too.
- **Not filed.** The "run `clean` after changing this macro" comments in
  `ptests/.native/src/test/scala/tests/BeanIntrospection.scala` and `tests/PublicIntConstants.scala` have
  some other, unidentified cause. They are harmless; reword them as "if a stale expansion is suspected".

### 5.2 `declaredFields` is empty for a class loaded from TASTy until its members are completed [R]

- **Status (2026-12-20):** not filed; still reproduces on Scala 3.10.1, which is still the latest stable release (3.10.2 is at RC3).

- **Repro:** [`sc-02-declaredfields-tasty-object`](sc-02-declaredfields-tasty-object/), with `lib`
  and `app` projects, on Scala 3.10.1 and 3.3.4.
  - `lib.Consts` (an object from another project, so loaded from TASTy) gives `declaredFields=[]`, while
    `declarations` lists `A` and `B`.
  - The same object compiled from source in the same run is fine.
  - Calling `declarations` first makes `declaredFields` correct.
  - Plain `val`s and `var`s are affected too, not only constants.
- **Workaround:** `tests/PublicIntConstants.scala` uses `declarations.filter(_.isValDef)`.

---

## 6. munit (1.3.7)

### 6.1 An exception thrown inside an assertion's comparison loses all its frames [R][S]

- **Status (2026-12-20):** not filed; still reproduces on munit 1.3.7.

- **Repro:** [`mu-01-munit-trims-equals-frames`](mu-01-munit-trims-equals-frames/). A user type's
  `equals` throws from a nested helper.
  - On the JVM the report shows only `munit.FunSuite.assertEquals` and the test lambda.
  - With `-- -F` the `Weird.equals` and `Weird.checkInvariant` frames come back.
  - On Native the reporter prints no stack frames at all, even for a plain throw; that is a separate
    observation, not investigated. A second test therefore applies munit's `StackTraces.trimStackTrace`
    directly and shows the same trimming.
- **Evidence (1.3.6):** `Assertions.scala:135-136` wraps the comparison in `StackTraces.dropInside`.
  `StackTraces.scala:27-50` cuts every frame inside it, for any exception, not only munit's own failures.
- **Local mitigation, not applied:** `Test / testOptions += Tests.Argument(TestFrameworks.MUnit, "-F")`.

---

## 7. scala-java-time (2.7.0 used here, checked on 2.11.0)

### 7.1 `TimeZone`: fixed offsets only (no DST), unknown IDs throw; the default zone was fixed in 2.11.0 [R]

- **Status (2026-12-20):** not filed; 2.11.0 is still the latest release, and main has had no fixes since.
- **Also missing (2.7.0, from the source):** the abstract class declares only `getRawOffset`. `getOffset(long)`,
  `getOffset(era, ...)`, `inDaylightTime`, `useDaylightTime`, `getDSTSavings`, `setRawOffset`,
  `observesDaylightTime` and `hasSameRules` don't exist. `getTimeZone` goes through `ZoneId.of`, so the JDK's custom
  IDs that `ZoneId.of` rejects throw instead of parsing (`GMT+8:00`, `GMT-0530`; pgjdbc's tests use them) or falling
  back to `GMT`.
- **Why it matters more since 2026-12-21:** the published jars no longer shadow `TimeZone` (4.9), so users' builds
  always link scala-java-time's. On 2.7.0 (the last release built with Scala 3.3, see the version note at the top)
  the default zone is also `UTC` until the application calls `TimeZone.setDefault`, and so is
  `ZoneId.systemDefault()`.

- **Repro:** [`sjt-01-timezone`](sjt-01-timezone/), on 2.11.0 with `scala-java-time-tzdb` and
  `TZ=Europe/Warsaw`.
  - `getTimeZone("Nonexistent/Zone")` throws `ZoneRulesException`; the JDK returns GMT.
  - `getTimeZone("Europe/Warsaw")` is a fixed-offset `SimpleTimeZone` (raw offset 1 h).
  - `getOffset`, `inDaylightTime`, `useDaylightTime` and `getDSTSavings` only produce linker *warnings*
    ("can't call ... on java.util.SimpleTimeZone"). The binary throws `UndefinedBehaviorError` at run time
    (compare 4.8). The JVM gives 2 h, `true`, `true` and 1 h.
- **Fixed in 2.11.0:** `java/util/SystemTimeZone.scala` reads `TZ`, `/etc/localtime` and `/etc/timezone`, so
  `getDefault` is correct when tzdb is on the classpath. Without tzdb it falls back to UTC silently. Our 2.7.0
  still has the old behaviour.
- **Workaround (since 2026-12-21):**
  - `core/org/virtuslab/jdbc/internal/RulesTimeZone.scala`: a `TimeZone` subclass backed by tzdb rules that
    implements the JDK's whole `TimeZone` API itself, so it works on scala-java-time's class and on the JDK-shaped
    one in `shims/`.
  - `core/org/virtuslab/jdbc/internal/TimeZones.scala`: the JDK's `getTimeZone` (custom IDs, `GMT` fallback), and
    `of(zone)`, which turns any `TimeZone` into a `RulesTimeZone`, finding a scala-java-time zone's rules again by
    its ID. `Calendar` converts its zone once per `setTimeZone`; `TimestampUtils` calls `TimeZones` instead of
    `TimeZone.getTimeZone`/`getOffset`.
  - The default zone is whatever `TimeZone.getDefault()` returns, as for the rest of the application (decided
    2026-12-22: detecting the system zone in the driver can't tell scala-java-time's built-in `UTC` from an
    application's `TimeZone.setDefault(UTC)`, and guessing wrong shifts timestamps silently). The README tells
    users to call `TimeZone.setDefault`.
  - `shims/java/util/TimeZone.scala` and `SimpleTimeZone.scala`: JDK-accurate classes for our tests;
    `core/org/virtuslab/jdbc/internal/SystemTimeZone.scala` detects the OS zone for them.
  - Known difference from the JDK: a `SimpleTimeZone` whose ID names a tzdb zone gets that zone's rules, not its
    raw offset (scala-java-time's zones are all `SimpleTimeZone`s, so they can't be told apart).
- **To report upstream:** DST and the missing members, custom IDs and the `GMT` fallback; the 2.11.0 default-zone
  fix exists only for Scala 3.9 users. Our `SystemTimeZone` and `RulesTimeZone` could be offered as the fix.
- **Removal:** once a scala-java-time release built for Scala 3.3 has a JDK-accurate `TimeZone`, delete
  `TimeZones`/`RulesTimeZone` and the `shims/` copies, and call `TimeZone` directly again (`Calendar`,
  `TimestampUtils`).

## 8. scala-java-locales (1.5.4 used here, checked on 1.6.0)

Since 2026-12-21 the published jars define none of these classes (4.9): users' builds link scala-java-locales'
`Format`, `DateFormat`, `SimpleDateFormat` and `Normalizer`.

### 8.1 `Format`, `DateFormat` and `SimpleDateFormat` are incomplete [R]

- **Status (2026-12-20):** not filed; 1.6.0 is still the latest release (main has only dependency updates); still reproduces with Scala Native 0.5.14 (2026-12-26).

- **Repro:** [`sjl-01-text-formats`](sjl-01-text-formats/). All claims hold on 1.6.0.
  - At run time: `java.text.Format` is not `Serializable`, and `getDateTimeInstance()` has the date-only pattern
    `"y MMM d"`. The JDK has `"MMM d, y, h:mm:ss a"`.
  - `link-clone`: `Unknown method java.text.Format.clone()`.
  - `link-dateformat`: `SimpleDateFormat.parse`, `setLenient`, `setTimeZone` and `getCalendar` are unknown, and so
    is the type `java.util.Calendar`.
  - `link-simpledateformat`: `format` itself cannot link, because it calls `Date.getYear` and other members that
    javalib lacks (1.9).
- **Source:** the `???` patterns are wider than first noted. `SimpleDateFormat.scala:46-67` covers
  G Y w W D F E u a k K h z Z X, and `format(obj, sb, pos)` and `parseObject` are `???` (`:76-82`).
- **Workaround:** the driver uses none of the three (`core/java/text/MessageFormat.scala`, which `GT` uses, extends
  `Format` and needs only its abstract members). Our tests use `SimpleDateFormat`, so `shims/java/text/Format.scala`,
  `DateFormat.scala` and `SimpleDateFormat.scala` (a full JDK port) are linked by the tests only. Users who call
  `SimpleDateFormat` themselves get scala-java-locales' version.
- **To report upstream:** everything above; our `SimpleDateFormat` port could be offered.
- **Removal:** delete the three `shims/` files.

### 8.2 `Normalizer`: truncates at NUL, mangles or throws on unpaired surrogates, needs a system libutf8proc [R]

- **Status (2026-12-20):** not filed; 1.6.0 is still the latest release; still reproduces with Scala Native 0.5.14 (2026-12-26).

- **Repro:** [`sjl-02-normalizer`](sjl-02-normalizer/) on 1.6.0.
  - `normalize("a\u0000b", NFKC)` is `"a"`.
  - `normalize(new StringBuilder("x\uD800y"), NFC)` throws `MalformedInputException`.
  - **New:** `normalize("x\uD800y", NFC)` is `"x?y"`; a `String` input has the surrogate silently replaced.
  - The JVM returns all three inputs unchanged.
  - Linking needs `libutf8proc`. There is none on this machine, so `repro.sh` downloads the utf8proc 2.12.0
    source from deb.debian.org (checksum verified) and builds a static library, unless pkg-config finds one.
- **Evidence (1.6.0):** `locales/NormalizerImpl.scala`:
  - `:20-27` work on a NUL-terminated C string;
  - `:33` converts a `String` through `toCString`;
  - `:37-39` encode with the `REPORT` action;
  - `:56` has `@link("utf8proc")`.
- **Workaround:** `pg/org/virtuslab/jdbc/postgres/internal/Normalizer.scala` with a bundled utf8proc (`utf8proc_map`
  with an explicit length). SASLprep (`com/ongres/stringprep/Stringprep.scala`), `pg/java/net/IDN.scala` and
  `pg/javax/security/auth/x500/X500Principal.scala` use it instead of `java.text.Normalizer`, so the driver
  doesn't need a system libutf8proc either.
- **To report upstream:** the NUL truncation, the surrogate handling and the system library.
- **Removal:** call `java.text.Normalizer` again and delete our `Normalizer` and the bundled sources.

---

## 9. pgjdbc

### 9.1 `leakHandle` relies on a write-only private field staying reachable [R]

- **Status (2026-12-20):** not filed; pgjdbc 42.7.15 (latest, from Maven Central sources) has the same private field and no `reachabilityFence`.

- **Repro:** [`pg-01-leakhandle-field-dropped`](pg-01-leakhandle-field-dropped/).
  - `javap` shows that Scala 3.10.1 compiles `private val leakHandle = new Object` (only passed to a registration
    call) to no field at all. A non-private `val` keeps the field.
  - On **both the JVM and Native**, the private handle is collected while its owner is still reachable; the
    public one stays alive.
- **pgjdbc side:**
  - `PgConnection.java:161` (field), `:403` (register), `StreamWrapper.java:145` and `:78`.
  - Java keeps the field only by javac convention: JLS 12.6.1 permits early collection, and pgjdbc's own
    `LazyCleanerImpl.java:239` comments out its "poor man's reachabilityFence".
- **Suggested pgjdbc change:** `Reference.reachabilityFence(leakHandle)` in `close()`. This is a robustness
  change, not a functional bug.
- **Workaround:** non-private `leakHandle` in `drv/jdbc/PgConnection.scala` and `drv/util/StreamWrapper.scala`. Keep it. The
  comments there also blame the Scala Native optimizer and say "fix upstream"; the cause is scalac's Constructors phase
  (`transform/Constructors.scala:126-127`), by design.

No functional pgjdbc bugs were found. Except for the three listed in section 11, the `TODO`/`FIXME`/`XXX`
markers in the driver are pgjdbc's own, copied verbatim.

---

## 10. Local leftovers and hacks (not upstream)

**Can be cleaned up:**
- the leftovers of fixed items: the `clone` overrides (1.9), the field updaters (4.3), `SqlDateTimeSupport.parseInt` (3);
- `drv/internal/openssl/OpenSslSocket.scala`: use the public `toSize.toPtr`/`toLong` instead of `Intrinsics` (4.7);
- `drv/util/SharedTimer.scala` and `LazyCleanerImpl.scala` omit pgjdbc's `Thread.setContextClassLoader` calls. The method
  exists and does nothing, so they could be restored 1:1.

**Comments to reword:**
- `leakHandle` in `drv/jdbc/PgConnection.scala` and `drv/util/StreamWrapper.scala` (9.1);
- "run clean after changing this macro" in `BeanIntrospection.scala` and `PublicIntConstants.scala` is unproven (5.1);
- `LazyCleanerShimTest`, `Utf8ShimTest`, `ArraysShimTest` and `TimerShimTest` say they test our shims; they test javalib's
  classes now (`TODO.md`).

**Deliberate local hacks** (keep; listed so reviewers know they exist):

| Where | What | Why |
|---|---|---|
| `drv/Driver.scala`, `drv/core/v3/QueryExecutorImpl.scala`, `drv/ds/common/BaseDataSource.scala` | constructors touch the companion object | Scala companions initialize lazily; Java static initializers don't |
| `drv/util/PGobject.scala`, `drv/plugin/AuthenticationPlugin.scala`, `drv/xml/PGXmlFactoryFactory.scala`, `drv/sspi/ISSPIClient.scala` | `@EnableReflectiveInstantiation` roots | instantiation by class name |
| `drv/hostchooser/GlobalHostStatusTracker.scala`, `drv/core/v3/adaptivefetch/AdaptiveFetchCache.scala`, `drv/jdbc/PgResultSet.scala`, `drv/jdbc/PgPreparedStatement.scala` | fields widened to `private[pkg]` | tests can't reflect (4.3) |
| `drv/jdbc/EscapedFunctions.scala` | `getFunction` always returns null | **public API divergence** (4.3); the class is deprecated |
| `drv/core/Oid.scala` | hand-written `ALL_OIDS` | no `getFields` |
| `drv/ds/common/BaseDataSource.scala` | copies fields instead of serializing | no object streams |
| `drv/util/OSUtil.scala`, `drv/jdbcurlresolver/PgPassParser.scala`, `drv/jdbcurlresolver/PgServiceConfParser.scala` | extra overloads taking an `Environment`; pgjdbc's signatures delegate with `Environment.system` | tests can't change what `System.getenv` returns on Native (no reflection; javalib's snapshot is immutable by design) (1.2) |
| `ptests/src/test/scala/org/postgresql/util/LazyCleanerTests.scala` | allocations in `@noinline` helpers | conservative stack scanning keeps frame-local objects alive (by design) |
| `drv/internal/openssl/KeySupport.scala` | loads OpenSSL's `legacy` provider on "unsupported" errors | PBE-MD5-DES `.pk8` keys |
| `core/org/virtuslab/jdbc/internal/RulesTimeZone.scala` | proleptic Gregorian calendar before 1582 | simplification |
| `pg/java/security/KeyStore.scala`, `pg/javax/crypto/Cipher.scala`, `pg/javax/net/ssl/SSLSocket.scala` | PKCS#12 only, PBE decryption only, client-only TLS | docs/SSL.md section 8 decisions |
| `build.sbt` (tests and bench) | `withServiceProviders("java.sql.Driver" -> ...)`, OpenSSL linking options | **every downstream user needs the same settings**; the README documents them |
| `initdb/03-replicas.sh` | standbys under `/tmp`, lost on `docker compose restart` | simpler than pgjdbc's setup |

---

## 11. Our "fix upstream" TODOs

Each `TODO: fix upstream when proven correct` in the code belongs to an item above:

| Where | Item |
|---|---|
| `core/java/lang/StrictMath.scala` | 3 |
| `core/org/virtuslab/jdbc/internal/TimeZones.scala`, `RulesTimeZone.scala`, `SystemTimeZone.scala` | 7.1 |
| `shims/java/text/Format.scala`, `DateFormat.scala`, `SimpleDateFormat.scala` | 8.1 (tests only) |
| `pg/org/virtuslab/jdbc/postgres/internal/Normalizer.scala` | 8.2 |
| `drv/util/ObjectFactory.scala` | 4.3 (by design, no upstream fix expected) |
| `drv/jdbc/PgConnection.scala`, `drv/util/StreamWrapper.scala` | 9.1 (cause is scalac; reword) |
