# Upstream issues, hacks and TODOs

This file lists every problem the pgjdbc port works around that belongs to another project.
It also records the local hacks and open TODOs found in the same sweep of the whole repository
(2026-11-18).

Each upstream item says:
- what is wrong;
- where our workaround lives;
- the evidence;
- a **reproducer** in [`upstream-issues/`](upstream-issues/);
- what to delete here once upstream is fixed.

The Scala Native items were filed on 2026-11-19 (scala-native#5324 to #5343); the other projects' items were not
filed. Their state was last checked on 2026-12-20: see [Upstream status](#upstream-status-2026-12-20) and the
**Status** line under each item.

## Reproducers

Every item has a standalone reproducer in `upstream-issues/<id>/`. It is a scala-cli snippet, or a small sbt
project for the build-tool items, and it does not depend on anything in this repository. Each reproducer has:
- `repro.scala`: header comment with the title, the expected (JDK) behaviour and the actual behaviour;
- `repro.sh`: runs it, on the JVM as well where a comparison helps, and ends with
  `RESULT: REPRODUCED`, `RESULT: NOT REPRODUCED` or `RESULT: INCONCLUSIVE (...)`.

To run them all: `upstream-issues/run-all.sh`. To run some: `upstream-issues/run-all.sh sn-01 sjt`.
The full log goes to `upstream-issues/run-all.log`.

**Versions the reproducers target** (latest stable on 2026-12-20): Scala 3.10.1, Scala Native 0.5.13, munit 1.3.7,
scala-java-time 2.11.0, scala-java-locales 1.6.0, sbt 1.13.2. They were first written against Scala Native 0.5.12,
munit 1.3.6 and sbt 1.13.1 (2026-11-19); the item texts below describe what was found then.
The project itself builds with Scala 3.3.9, Scala Native 0.5.14, munit 1.3.7, scala-java-time 2.7.0 and
scala-java-locales 1.5.4 (2026-12-21). Those two are the last releases built with Scala 3.3: scala-java-time 2.8.0
and later and scala-java-locales 1.6.0 are built with Scala 3.9, so depending on them would move users off the 3.3
LTS line. Fixes in their newer releases therefore don't help this project until it leaves 3.3.

**Status tags:**
- **[R]** reproduced on the versions above;
- **[NR]** not reproduced; the item is kept only so the claim isn't made again;
- **[S]** also confirmed by reading the upstream source (file and line given);
- **[F]** fixed in a released version (named in the item's **Status** line);
- **[F-main]** fixed on the upstream main branch, not released yet.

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
| [sn-01](upstream-issues/sn-01-hashset-containsall/) | 1.1 `HashSet.containsAll`/`equals` crash | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5327](https://github.com/scala-native/scala-native/issues/5327): closed, fixed in 0.5.13 |
| [sn-02](upstream-issues/sn-02-getenv-uppercase/) | 1.2 `getenv(name)` upper-cases | SN javalib | REPRODUCED | [#5328](https://github.com/scala-native/scala-native/issues/5328): closed, fixed on main (#5395) |
| [sn-03](upstream-issues/sn-03-utf8-malformed/) | 1.3 UTF-8 malformed lengths | SN javalib | REPRODUCED | [#5329](https://github.com/scala-native/scala-native/issues/5329): closed, fixed on main (#5404) |
| [sn-04](upstream-issues/sn-04-arrays-tostring-quadratic/) | 1.4 quadratic `Arrays.toString` | SN javalib | REPRODUCED | [#5330](https://github.com/scala-native/scala-native/issues/5330): closed, fixed on main (#5390) |
| [sn-05](upstream-issues/sn-05-phantomreference/) | 1.5 `PhantomReference` never enqueued | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5331](https://github.com/scala-native/scala-native/issues/5331): closed, fixed in 0.5.13 |
| [sn-06](upstream-issues/sn-06-softreference/) | 1.6 `SoftReference` never cleared | SN javalib | NOT REPRODUCED (fixed in 0.5.13, Immix/Commix) | [#5332](https://github.com/scala-native/scala-native/issues/5332): closed, fixed in 0.5.13 |
| [sn-07](upstream-issues/sn-07-weakreference-double-enqueue/) | 1.7 `WeakReference` enqueued twice | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5333](https://github.com/scala-native/scala-native/issues/5333): closed, fixed in 0.5.13 |
| [sn-08](upstream-issues/sn-08-referencequeue-remove-zero/) | 1.8 `ReferenceQueue.remove(timeout)` hangs | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5334](https://github.com/scala-native/scala-native/issues/5334): closed, fixed in 0.5.13 |
| [sn-09](upstream-issues/sn-09-date-gettime-clone/) | 1.9 `java.util.Date` | SN javalib | REPRODUCED | [#5335](https://github.com/scala-native/scala-native/issues/5335): closed, fixed on main (#5382); [#2424](https://github.com/scala-native/scala-native/issues/2424) (deprecated API): open |
| [sn-10](upstream-issues/sn-10-properties-getproperty-recursion/) | 2.1 `Properties` delegation | SN javalib | REPRODUCED | [#5336](https://github.com/scala-native/scala-native/issues/5336): closed, fixed on main (#5392) |
| [sn-11](upstream-issues/sn-11-reflect-exceptions-ctors/) | 2.2 reflect exception constructors | SN javalib | NOT REPRODUCED (fixed in 0.5.13) | [#5337](https://github.com/scala-native/scala-native/issues/5337): closed, fixed in 0.5.13 |
| [sn-12](upstream-issues/sn-12-resourcebundle-getbundle/) | 2.3 `ResourceBundle.getBundle` | SN javalib | REPRODUCED | [#5338](https://github.com/scala-native/scala-native/issues/5338): open |
| [sn-13](upstream-issues/sn-13-classloader-getresources/) | 2.4 `ClassLoader.getResource(s)` | SN javalib | REPRODUCED | [#5339](https://github.com/scala-native/scala-native/issues/5339): closed, fixed on main (#5408) |
| [sn-14](upstream-issues/sn-14-formatter-date-conversions/) | 2.5 `Formatter` `%t` | SN javalib | REPRODUCED | [#989](https://github.com/scala-native/scala-native/issues/989) (existing): open |
| [sn-15](upstream-issues/sn-15-aclentry-empty/) | 2.6 empty `AclEntry` | SN javalib | REPRODUCED | [#5340](https://github.com/scala-native/scala-native/issues/5340): closed, fixed on main (#5410) |
| [sn-16](upstream-issues/sn-16-missing-jdk-classes/) | 3 missing JDK classes (111 references) | SN javalib | REPRODUCED | [#5326](https://github.com/scala-native/scala-native/issues/5326): open |
| [sn-17](upstream-issues/sn-17-class-assubclass/) | 4.1 `Class.asSubclass` | SN nativelib | REPRODUCED | [#5341](https://github.com/scala-native/scala-native/issues/5341): closed, fixed on main (#5406) |
| [sn-18](upstream-issues/sn-18-array-class-names/) | 4.2 array component types and names | SN nativelib | REPRODUCED | [#4845](https://github.com/scala-native/scala-native/issues/4845) (existing): open |
| [sn-19](upstream-issues/sn-19-no-member-reflection/) | 4.3 no member reflection (by design) | SN nativelib | REPRODUCED (field updaters work since 0.5.13) | not filed (by design) |
| [sn-20](upstream-issues/sn-20-reflective-instantiation-incremental/) | 4.6b lost reflective registration | SN + scalac | REPRODUCED (JDK-named root only) | [#5342](https://github.com/scala-native/scala-native/issues/5342): closed, won't fix (known limitation) |
| [sn-21](upstream-issues/sn-21-test-runner-output/) | 4.5 test output hidden from sbtn | SN test runner | NOT REPRODUCED (fixed in 0.5.13) | [#5343](https://github.com/scala-native/scala-native/issues/5343): closed, fixed in 0.5.13 |
| [sn-22](upstream-issues/sn-22-typecheck-jdk-link-javalib/) | 4.6 JDK type-check vs javalib link | SN toolchain | NOT REPRODUCED (now a link error, fixed in 0.5.13) | [#5325](https://github.com/scala-native/scala-native/issues/5325): closed, fixed in 0.5.13 |
| [sn-23](upstream-issues/sn-23-long-to-ptr/) | 4.7 `Long` to `Ptr` conversion | SN nativelib | NOT REPRODUCED (public API exists) | not filed (fixed) |
| [sn-24](upstream-issues/sn-24-linker-accepts-missing-method/) | 4.8 linker accepts missing instance methods | SN toolchain | NOT REPRODUCED (now a link error, fixed in 0.5.13) | [#5324](https://github.com/scala-native/scala-native/issues/5324): closed, fixed in 0.5.13 |
| [sn-25](upstream-issues/sn-25-socket-buffer-size-linux/) | 2.7 socket buffer sizes doubled on Linux | SN javalib | REPRODUCED (0.5.14, Linux only) | [#5826](https://github.com/scala-native/scala-native/issues/5826): open |
| [sn-26](upstream-issues/sn-26-throwable-null-cause/) | 2.8 null constructor cause counts as unset | SN javalib | REPRODUCED (0.5.13) | not filed |
| [sn-27](upstream-issues/sn-27-socket-timeout-granularity-linux/) | 2.9 socket read timeouts rounded to kernel ticks on Linux | SN javalib | REPRODUCED (0.5.13, Linux only) | not filed |
| [sc-01](upstream-issues/sc-01-macro-incremental/) | 5.1 macro incremental compile | Scala 3 / zinc | NOT REPRODUCED |  |
| [sc-02](upstream-issues/sc-02-declaredfields-tasty-object/) | 5.2 `declaredFields` empty | Scala 3 | REPRODUCED (3.10.1 and 3.3.4) | not filed |
| [mu-01](upstream-issues/mu-01-munit-trims-equals-frames/) | 6.1 trimmed `equals` frames | munit | REPRODUCED (1.3.7) | not filed |
| [sjt-01](upstream-issues/sjt-01-timezone/) | 7.1 `TimeZone` | scala-java-time | REPRODUCED (default zone fixed in 2.11.0) | not filed |
| [sjl-01](upstream-issues/sjl-01-text-formats/) | 8.1 `java.text` formats | scala-java-locales | REPRODUCED | not filed |
| [sjl-02](upstream-issues/sjl-02-normalizer/) | 8.2 `Normalizer` | scala-java-locales | REPRODUCED | not filed |
| [pg-01](upstream-issues/pg-01-leakhandle-field-dropped/) | 9.1 `leakHandle` dropped | pgjdbc / scalac | REPRODUCED (JVM and Native; unchanged in pgjdbc 42.7.15) | not filed |

---

## Upstream status (2026-12-20)

Of the 20 Scala Native issues filed on 2026-11-19, 17 are closed:

- **Fixed in 0.5.13, which this project already uses:** 1.1, 1.5, 1.6, 1.7, 1.8, 2.2, 4.5, 4.6 and 4.8. The local
  workarounds for 1.1 (sorted lists in `MultiHostsConnectionTests`), 1.5 (`WeakReference` in place of
  `PhantomReference`), 1.6 (the `SoftReference` alias in `AsciiStringInterner`), 1.7 (`CleanupReference`),
  1.8 (`removeWithTimeout`) and 2.2 (the reflect exception shadows) were removed from the driver on 2026-12-20,
  except 1.1's, which is in a test and waits for approval.
  4.3's field updaters are also available since 0.5.13.
- **Fixed on main after 0.5.13 was released (2026-11-24):** 1.2, 1.3, 1.4, 1.9 (`getTime`/`clone` only), 2.1, 2.4,
  2.6 and 4.1. No snapshot is published, so they could not be tested; they all still reproduce on 0.5.13. Keep
  the workarounds until the next release.
- **Closed as a known limitation:** 4.6b ([#5342](https://github.com/scala-native/scala-native/issues/5342)).
- **Still open:** [#5326](https://github.com/scala-native/scala-native/issues/5326) (section 3) and [#5338](https://github.com/scala-native/scala-native/issues/5338) (2.3), plus the pre-existing [#989](https://github.com/scala-native/scala-native/issues/989) (2.5), [#4845](https://github.com/scala-native/scala-native/issues/4845) (4.2)
  and [#2424](https://github.com/scala-native/scala-native/issues/2424) (deprecated `Date` API).

Nothing was filed for the other projects (sections 5 to 9). None has a release that fixes its item: the latest
versions (Scala 3.10.1, munit 1.3.7, scala-java-time 2.11.0, scala-java-locales 1.6.0, pgjdbc 42.7.15) still
reproduce them.

## 1. Scala Native javalib 0.5.12: bugs

### 1.1 `HashSet.containsAll` and `equals` throw `UndefinedBehaviorError` [R][S] [F]

- **Status (2026-12-20):** [#5327](https://github.com/scala-native/scala-native/issues/5327) closed: fixed in 0.5.13 by [#5312](https://github.com/scala-native/scala-native/pull/5312) (`HashSet` rebuilt on `HashMap`). The project is on 0.5.13, so the workaround can be removed (see **Removal**); it is in a test, so that waits for approval.

- **Repro:** [`sn-01-hashset-containsall`](upstream-issues/sn-01-hashset-containsall/). On Native, `containsAll`,
  `HashSet.equals` and `LinkedHashSet.equals` all throw `UndefinedBehaviorError`. The JVM prints `OK` for all three.
- **Evidence:**
  - `java/util/HashSet.scala:31-32` is `override def containsAll(c: Collection[_]) = c.iterator().scalaOps.forall(contains)`.
  - javalib is compiled with Scala 2, which infers `Nothing` as the eta-expanded lambda's parameter type
    from the `Collection[_]` wildcard. The published `HashSet$$Lambda$1.nir` refers to
    `containsAll$$anonfun$1(scala.runtime.Nothing$)Z`.
  - Scala Native treats a `Nothing`-typed argument as unreachable code. This is the only lambda in javalib
    with a `Nothing$` parameter.
  - `AbstractSet.equals` calls `containsAll`.
- **Suggested fix:** `forall(x => contains(x))`, or the while loop `AbstractCollection.containsAll` already uses.
- **Workaround:** `tests/MultiHostsConnectionTests.scala:95-106` compares sorted lists (`sortedList`, with a TODO).
  The driver never calls these methods. A local shadow is impossible, because `LinkedHashSet` depends on
  javalib's private `Box`.
- **Removal:**
  - Restore pgjdbc's `assertEquals(new HashSet(...), connectedHosts)`.
  - Drop `sortedList`.
  - Drop the PLAN.md 2.3 row.

### 1.2 `System.getenv(name)` upper-cases the name on Unix [R][S] [F-main]

- **Status (2026-12-20):** [#5328](https://github.com/scala-native/scala-native/issues/5328) closed: fixed on main by [#5395](https://github.com/scala-native/scala-native/pull/5395), merged after 0.5.13; still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-02-getenv-uppercase`](upstream-issues/sn-02-getenv-uppercase/). `getenv("repro_lower_var")` is `null`,
  while `getenv().get("repro_lower_var")` is `"hello"`. A mixed-case name behaves the same way.
- **Evidence:**
  - `java/lang/System.scala:78` is `def getenv(key: String) = envVars.get(key.toUpperCase())`.
  - The Unix map built by `getEnvsUnix()` (`:492-507`) keeps the original case. Only the Windows branch
    upper-cases keys.
- **Workaround:** none. The driver mostly reads upper-case names. `drv/ssl/SingleCertValidatingFactory.scala:84`
  reads a user-supplied `env:<name>`, so a lower-case name silently fails there.
- **Side effect of the fix (0.5.14):** `getenv(name)` no longer reads the map `getenv()` returns. It scans a
  separate byte snapshot of `environ` (`EnvVars.rawUnixEntries`). The JDK serves both from one map
  (`ProcessEnvironment.theUnmodifiableEnvironment`), and system-stubs, which pgjdbc's `PgPassParserTest` and
  `PgServiceConfParserTest` use, edits that map. Our test helper did the same until 0.5.14, so 20 tests failed
  after the bump. A Scala Native maintainer agreed (2026-12-22) that one map should serve both again; not filed
  yet. We no longer depend on it: since 2026-12-22 the driver's environment readers take an `Environment`
  argument in an overload (`pg/org/virtuslab/jdbc/postgres/internal/Environment.scala`), and the Native tests
  pass one instead of changing the process environment. Only the JVM tests, which run real pgjdbc, still edit
  the JDK's map, as system-stubs does.

### 1.3 UTF-8 decoder: wrong malformed-input length for a 3- or 4-byte sequence cut short after its second byte [R][S] [F-main]

- **Status (2026-12-20):** [#5329](https://github.com/scala-native/scala-native/issues/5329) closed: fixed on main by [#5404](https://github.com/scala-native/scala-native/pull/5404); still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-03-utf8-malformed`](upstream-issues/sn-03-utf8-malformed/).
  - Six inputs differ: `E0 80 41`, `E0 9F 41`, `F0 80 41`, `F0 8F 41`, `F4 90 41`, `F5 80 41`. Each gives
    `FFFD 0041` on Native and `FFFD FFFD 0041` on the JDK, through both `new String` and `Charset.decode`.
  - Full-length overlong or out-of-range sequences (`E0 80 80`, `F0 80 80 80`, `F7 80 80 80`) agree with the JDK.
  - pgjdbc's `DatabaseEncodingTests.truncatedUTF8Decode` catches this.
- **Evidence:** `niocharset/UTF_8.scala:118, 128, 194-195` check only `(b & 0xc0) != 0x80` on the second byte.
  The JDK's lead-specific ranges are missing (`E0` needs `A0..BF`, `F0` needs `90..BF`, `F4` needs `80..8F`),
  and `F5..F7` are given length 4.
- **Workaround:** `core/niocharset/UTF_8.scala` is a full copy of javalib's decoder with the JDK's
  `isMalformed3_2`/`isMalformed4_2` checks (TODO at `:17`). It is tested by
  `scala-native-jdbc-postgres/src/test/scala/Utf8ShimTest.scala`.
  - Side effect: the copy drops javalib's `in.hasPointer()` fast path for direct buffers, because
    `pointer()` does not type-check against the JDK.
- **Removal:** delete `core/niocharset/UTF_8.scala` and `Utf8ShimTest`.

### 1.4 `Arrays.toString` takes quadratic time [R][S] [F-main]

- **Status (2026-12-20):** [#5330](https://github.com/scala-native/scala-native/issues/5330) closed: fixed on main by [#5390](https://github.com/scala-native/scala-native/pull/5390); still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-04-arrays-tostring-quadratic`](upstream-issues/sn-04-arrays-tostring-quadratic/), timed on an
  `Array[Int]` on Apple Silicon:

  | Elements | Native `Arrays.toString` |
  |---|---|
  | 1k | 5.6 ms |
  | 8k | 161 ms |
  | 32k | 2.3 s |
  | 64k | about 6 s |

  A `StringBuilder` loop in the same program takes 7 ms at 64k; the JVM takes 2.6 ms.
- **Evidence:** `java/util/Arrays.scala:933-948` builds the result with `result += ", "; result += a(i)` on a `String`.
- **Workaround:** `core/java/util/Arrays.scala` (TODO at `:944`) uses a `StringBuilder`.
  - The shadow is a stale **0.5.8** copy, and so is its companion `core/java/util/ArraysJDK9Methods.scala`.
  - That companion still has the eta-expansions `compareNullsFirst[T] _` (lines 968 and 1002), which 0.5.12
    replaced with direct calls. Our shadow therefore reverts upstream changes.
  - Refresh both from 0.5.12 until upstream is fixed.
- **Removal:** delete both files and `ArraysShimTest`.

### 1.5 `PhantomReference` is never enqueued [R][S] [F]

- **Status (2026-12-20):** [#5331](https://github.com/scala-native/scala-native/issues/5331) closed: fixed in 0.5.13 by [#5368](https://github.com/scala-native/scala-native/pull/5368) (soft and phantom references in Immix and Commix). The project is on 0.5.13; the workaround was removed on 2026-12-20 (as described under **Removal**).

- **Repro:** [`sn-05-phantomreference`](upstream-issues/sn-05-phantomreference/). On Native, 0 of 1000 collectable
  phantom references are enqueued; the `WeakReference` control enqueues 1000. The JVM enqueues 1000 of each.
- **Evidence:** `java/lang/ref/PhantomReference.scala:3-9` is `extends Reference[T](null)`. The referent and the
  queue are dropped, and only `WeakReference` registers with `WeakReferenceRegistry`.
- **Workaround:** `WeakReference` is used instead in:
  - `drv/util/LazyCleanerImpl.scala:182-190` (`Node`);
  - `drv/core/v3/QueryExecutorImpl.scala:2765-2768` and `:4006-4035` (`CleanupReference`);
  - `drv/core/v3/Portal.scala:25-28`;
  - `drv/core/v3/SimpleQuery.scala:56-59`.
- **Removal:** go back to `PhantomReference` in those four files. Keep the double-enqueue guard (1.7) until that
  item is fixed too.

### 1.6 `SoftReference` is a strong reference [R][S] [F]

- **Status (2026-12-20):** [#5332](https://github.com/scala-native/scala-native/issues/5332) closed: fixed in 0.5.13 by [#5368](https://github.com/scala-native/scala-native/pull/5368) for Immix and Commix; under Boehm soft references stay strong. The first reproducer read the referent in `main`'s frame, where conservative stack scanning kept it alive; it now reads it in a `@noinline` helper and is cleared at about 176 MB of 256 MB (JVM: 168 MB). The project is on 0.5.13; the workaround was removed on 2026-12-20 (as described under **Removal**).

- **Repro:** [`sn-06-softreference`](upstream-issues/sn-06-softreference/). A 64 MB array is held through a
  `SoftReference` while the program allocates 8 MB chunks, with a 256 MB heap.
  - The JVM clears the reference and enqueues it.
  - Native never clears it and aborts with `[ScalaNative GC|Error] Out of heap space`. It is a process abort,
    not a catchable `OutOfMemoryError`.
- **Evidence:** `java/lang/ref/SoftReference.scala:3-11` is only `extends Reference[T](referent)`. There is no
  registry and no clearing, and the queue is ignored.
- **Workaround:** `drv/core/AsciiStringInterner.scala:13-17` aliases `WeakReference` as `SoftReference`.
- **Removal:** delete the alias and import `java.lang.ref.SoftReference`.

### 1.7 A `WeakReference` can be enqueued more than once [R][S] [F]

- **Status (2026-12-20):** [#5333](https://github.com/scala-native/scala-native/issues/5333) closed: fixed in 0.5.13 by [#5368](https://github.com/scala-native/scala-native/pull/5368). The project is on 0.5.13; the workaround was removed on 2026-12-20 (as described under **Removal**).

- **Repro:** [`sn-07-weakreference-double-enqueue`](upstream-issues/sn-07-weakreference-double-enqueue/).
  - **Case A:** after `enqueue()` and `poll()`, a second `enqueue()` returns `true` and the reference is polled
    again. The JDK returns `false`.
  - **Case B:** after `r.enqueue(); q.poll()`, the next GC that collects any weak referent puts `r` back in the
    queue.
- **Evidence:**
  - `java/lang/ref/WeakReference.scala:52-59`: `enqueue()` checks only `!enqueued`, and `markDequeued()`
    (around `:77`, called from `ReferenceQueue.dequeue`) resets the flag.
  - A manual `enqueue()` does not unlink the reference from `WeakReferenceRegistry`.
  - pgjdbc calls `ref.clear(); ref.enqueue()`, so a polled reference comes back.
- **Workaround:** `drv/core/v3/QueryExecutorImpl.scala:4006-4035` (`CleanupReference` with an `everEnqueued` flag).
  The comment at `:4010` blames `clear()` calling `enqueue()`, which was true only in 0.5.8. Fix the comment.
- **Removal:** delete `CleanupReference`.

### 1.8 `ReferenceQueue.remove(timeout)` hangs forever, usually on the first few calls [R][S] [F]

- **Status (2026-12-20):** [#5334](https://github.com/scala-native/scala-native/issues/5334) closed: fixed in 0.5.13 by [#5366](https://github.com/scala-native/scala-native/pull/5366). The project is on 0.5.13; the workaround was removed on 2026-12-20 (as described under **Removal**).

- **Repro:** [`sn-08-referencequeue-remove-zero`](upstream-issues/sn-08-referencequeue-remove-zero/). A worker
  calls `remove(1..20)` on an empty queue, with a 10 s watchdog.
  - The JVM finishes all 300 calls.
  - Native hung within the first 17 calls in 8 of 9 runs, often on call #1.
  - A single `remove(20)` hung on its first call; `remove(100)` hung in 2 of 3 runs.
- **Evidence:** `java/lang/ref/ReferenceQueue.scala:31-45` (0.5.10 and later) returns null only when
  `remaining < 0` and otherwise calls `wait(remaining)`.
  - `wait` wakes just after the deadline, usually still in the same `currentTimeMillis` millisecond, so the
    loop computes `remaining == 0` and calls `wait(0)`, which waits forever.
  - The fix is `<= 0`, preferably with `nanoTime`.
  - 0.5.8 and 0.5.9 were worse: `wait(... .min(0L))` always waited forever.
- **Workaround:** `drv/util/LazyCleanerImpl.scala:275-306` (`removeWithTimeout`, TODO at `:282`). **It is still
  required on 0.5.12.** Its scaladoc (`:45-50`) and the PLAN.md 2.3 row describe the 0.5.8 code; update them,
  but keep the workaround.
- **Removal:** use `queue.remove(timeoutMillis)`.

### 1.9 `java.util.Date`: methods bypass `getTime`, wrong `clone`, deprecated API missing [R][S] [F-main]

- **Status (2026-12-20):** [#5335](https://github.com/scala-native/scala-native/issues/5335) closed: `getTime` and `clone` fixed on main by [#5382](https://github.com/scala-native/scala-native/pull/5382); still reproduces on 0.5.13. The deprecated API is [#2424](https://github.com/scala-native/scala-native/issues/2424), open. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-09-date-gettime-clone`](upstream-issues/sn-09-date-gettime-clone/), with a subclass whose `getTime`
  returns 42 (constructed with 0).
  - `after`, `before`, `compareTo`, `equals` and `hashCode` all use the field, not `getTime`.
  - `clone().getClass` is `java.util.Date`.
  - `deprecated/` checks 22 deprecated members, and none links. They include `Date(int, int, int)`,
    `getYear`, `getTimezoneOffset` and `toLocaleString`.
- **Evidence:** `java/util/Date.scala:15-44`:
  - `class Date(var milliseconds: Long)`;
  - the comparison methods read `milliseconds`;
  - `clone()` is `new Date(milliseconds)`.
- **Workaround:**
  - `core/java/sql/SqlDateTimeSupport.scala` re-implements the accessors.
  - `core/java/sql/Date.scala:47`, `Time.scala:48` and `Timestamp.scala:185-226` override them.
  - `clone` is overridden at `Date.scala:122`, `Time.scala:129` and `Timestamp.scala:230`.
  - `Timestamp.scala:13-17` stores milliseconds in the parent because the parent bypasses `getTime`.
  - See 4.6: the overrides of JDK-only members are themselves risky.
- **Removal:** delete the `clone` overrides and call `super` from the accessors.

---

## 2. Scala Native javalib 0.5.12: divergences from the JDK

### 2.1 `Properties`: inverted `getProperty` delegation, overridable `get`, `defaults` is a `val` [R][S] [F-main]

- **Status (2026-12-20):** [#5336](https://github.com/scala-native/scala-native/issues/5336) closed: fixed on main by [#5392](https://github.com/scala-native/scala-native/pull/5392), including an assignable `defaults`; still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-10-properties-getproperty-recursion`](upstream-issues/sn-10-properties-getproperty-recursion/).
  - A subclass overriding `getProperty(k, d)` to call `super.getProperty(k)` returns `"d"` on the JVM. On Native
    it recurses until the process dies with `Unhandled signal 11` (exit status 11).
  - `getProperty` also goes through an overridden `get()`.
  - `defaults-field/`: assigning `defaults = d` fails to link on Native (`Unknown field java.util.Properties`).
- **Evidence:** `java/util/Properties.scala:27-38` (`getProperty(key)` calls `getProperty(key, null)`, which reads
  `get(key)`). `:11`: `protected val defaults`.
- **Workaround:** `drv/util/ExpressionProperties.scala:32-42` reads through `(this: Hashtable).get(key)` (TODO at `:38`).
- **Removal:** restore pgjdbc's `super.getProperty(key)`.

### 2.2 `InvocationTargetException` and `UndeclaredThrowableException` have no constructors or accessors [R][S] [F]

- **Status (2026-12-20):** [#5337](https://github.com/scala-native/scala-native/issues/5337) closed: fixed in 0.5.13 by [#5089](https://github.com/scala-native/scala-native/pull/5089). The project is on 0.5.13; the workaround was removed on 2026-12-20 (as described under **Removal**).

- **Repro:** [`sn-11-reflect-exceptions-ctors`](upstream-issues/sn-11-reflect-exceptions-ctors/). All six members
  fail to link: the `(Throwable)` and `(Throwable, String)` constructors, `getTargetException` and
  `getUndeclaredThrowable`.
- **Workaround:** `pg/java/lang/reflect/{InvocationTargetException,UndeclaredThrowableException}.scala` shadow
  javalib's classes. Which definition links depends on classpath order.
- **Removal:** delete both files.

### 2.3 `ResourceBundle.getBundle` is missing [R][S]

- **Status (2026-12-20):** [#5338](https://github.com/scala-native/scala-native/issues/5338) open, no activity; still reproduces on 0.5.13.

- **Repro:** [`sn-12-resourcebundle-getbundle`](upstream-issues/sn-12-resourcebundle-getbundle/). All three
  `getBundle` overloads fail to link. `exists/` shows that `MissingResourceException` and a hand-made
  `ResourceBundle` subclass work.
- **Evidence:** the companion's `getBundle` overloads in `java/util/ResourceBundle.scala` are commented out.
- **Workaround (since 2026-12-21):** no shadow class (a shadow of a javalib class loses to javalib in users'
  builds, see 4.9). `drv/util/GT.scala` has no bundle, so messages stay untranslated; `java.util.logging`
  (`core/java/util/logging/ResourceBundles.scala`) throws `MissingResourceException` for every bundle name.
- **Removal:** call `ResourceBundle.getBundle` again in `GT` and `ResourceBundles` once it exists upstream.

### 2.4 `ClassLoader` has only `getResourceAsStream` [R][S] [F-main]

- **Status (2026-12-20):** [#5339](https://github.com/scala-native/scala-native/issues/5339) closed: fixed on main by [#5408](https://github.com/scala-native/scala-native/pull/5408); still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-13-classloader-getresources`](upstream-issues/sn-13-classloader-getresources/).
  - `getSystemResource` and `getSystemResources` fail to link.
  - `getResource` fails to link with `Unknown type java.net.URL`.
  - `getResources(String)` **links without error and throws `UndefinedBehaviorError` when called** (see 4.8).
- **Workaround:** `drv/Driver.scala:447-451` returns an empty enumeration, so `org/postgresql/driverconfig.properties`
  is never loaded.
- **Removal:** restore pgjdbc's `cl.getResources(name)` loop.

### 2.5 `java.util.Formatter` has no date/time conversions (`%t`, `%T`) [R][S]

- **Status (2026-12-20):** tracked by [#989](https://github.com/scala-native/scala-native/issues/989) (open since 2018, not filed by us); still reproduces on 0.5.13.

- **Repro:** [`sn-14-formatter-date-conversions`](upstream-issues/sn-14-formatter-date-conversions/).
  `String.format("%tY", ...)`, `%tm` and `%tF` throw `UnknownFormatConversionException: Conversion = 't'`.
- **Evidence:** `java/util/FormatterImpl.scala:259-442` handles only `b h s c d o x e f g a`.
- **Workaround:** `core/java/util/logging/SimpleFormatter.scala:106` onward (`LogFormat`).
- **Removal:** drop `LogFormat` and use `String.format`.

### 2.6 `AclEntry` is an empty class [R][S] [F-main]

- **Status (2026-12-20):** [#5340](https://github.com/scala-native/scala-native/issues/5340) closed: fixed on main by [#5410](https://github.com/scala-native/scala-native/pull/5410); still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-15-aclentry-empty`](upstream-issues/sn-15-aclentry-empty/). `AclEntry.newBuilder`
  (`AclEntry$Builder`), `AclEntryType`, `AclEntryPermission` and `AclEntryFlag` fail to link.
  `AclFileAttributeView` exists.
- **Workaround:** `pg/java/nio/file/attribute/AclEntry*.scala` (4 files).
- **Removal:** delete them.

### 2.7 `Socket.getReceiveBufferSize`/`getSendBufferSize` return twice the set value on Linux [R][S] (0.5.13)

- **Status (2026-12-21):** filed as [#5826](https://github.com/scala-native/scala-native/issues/5826); reproduced on 0.5.14 (Linux 6.8 aarch64, in Docker; the JVM in the same container reads back the set values). `ConnectionTests.pGStreamSettings` is marked expected to fail on Scala Native on Linux until the fix is released.

- **Found:** 2026-11-26, first Linux run of the Native suite (Arch x86_64). `tests/ConnectionTests.scala`
  `pGStreamSettings` fails: `getReceiveBufferSize()` returns 8192 after pgjdbc's `PGStream` sets 2048.
- **Repro:** [`sn-25-socket-buffer-size-linux`](upstream-issues/sn-25-socket-buffer-size-linux/). On a connected
  socket, `setReceiveBufferSize(8192)`/`setSendBufferSize(8192)` read back as 16384 on Native and 8192 on the JVM
  (65536 reads back as 131072). macOS doesn't double the values, so both platforms agree there.
- **Evidence:** Linux stores twice the requested `SO_RCVBUF`/`SO_SNDBUF` (socket(7)), and the JDK halves what
  `getsockopt` returns on Linux so the option reads back as set. javalib
  `java/net/AbstractPlainSocketImpl.scala:431-480` (`getOption`) returns the raw `getsockopt` value.
- **Workaround:** none. The test fails on Linux (`TODO.md`, "Before the first release").
- **Removal:** nothing to delete; the test passes once javalib halves the value on Linux.

### 2.8 A null cause passed to a constructor counts as "not set", so a later `initCause` succeeds [R][S] (0.5.13)

- **Found:** 2026-11-26, porting the `java.sql` exception constructors (ISS-293).
- **Repro:** [`sn-26-throwable-null-cause`](upstream-issues/sn-26-throwable-null-cause/).
  - `new Exception("m", null).initCause(x)` throws `IllegalStateException` on the JVM, and succeeds on Native.
  - The same holds for `new Exception(null: Throwable)` and `new RuntimeException("m", null)`.
  - With a non-null constructor cause both platforms throw.
- **Evidence:** javalib `java/lang/Throwables.scala:5-11` keeps the cause in `private var e`, with `null` doubling
  as "not set"; `initCause` (`:75-95`) throws only `if (e != null)`. The JDK marks "not set" with `cause == this`,
  and every constructor with a cause parameter sets the cause, even to null.
- **Workaround:** none possible in a subclass. `core/java/sql/SQLException.scala` and its subclasses fix the cause
  exactly where the JDK does, which is observable only for a non-null cause. `scala-native-jdbc-postgres/src/test/scala/JdbcApiShimTest.scala:98`
  uses non-null causes for these assertions and explains why in a `// Scala Native:` comment.
- **Removal:** use null causes in that test again.

### 2.9 Socket read timeouts are rounded up to whole kernel ticks on Linux [R][S] (0.5.13)

- **Found:** 2026-12-06, first full benchmark run on Linux (Ryzen 7 5800X3D, Arch, `CONFIG_HZ=300`).
  `Notify` takes 6.8 ms per call against pgjdbc's 1.2 ms on the JVM; on macOS the two were within 1.2–1.4×.
  - Cause: after each notification, pgjdbc's `PGStream.hasMessagePending` polls once more with `setSoTimeout(1)`,
    and that one timed-out read takes 6.7 ms on Native.
- **Repro:** [`sn-27-socket-timeout-granularity-linux`](upstream-issues/sn-27-socket-timeout-granularity-linux/).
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

## 3. Scala Native javalib 0.5.12: missing classes and members [R][S]

- **Status (2026-12-20):** the gaps not tracked elsewhere are [#5326](https://github.com/scala-native/scala-native/issues/5326), open, no activity; still reproduces on 0.5.13. Others are tracked by [#4223](https://github.com/scala-native/scala-native/issues/4223) (`StrictMath`), [#987](https://github.com/scala-native/scala-native/issues/987) (`Calendar`), [#4852](https://github.com/scala-native/scala-native/issues/4852) (object streams) and [#4932](https://github.com/scala-native/scala-native/issues/4932).

- **Repro:** [`sn-16-missing-jdk-classes`](upstream-issues/sn-16-missing-jdk-classes/). It checks 111 references,
  one per line, linking them together and then individually for anything the combined link didn't report.
  All 111 are missing.
  - `Runtime.maxMemory()` **links and throws `UndefinedBehaviorError` at run time** (see 4.8). Every other
    reference fails at link time.
- Each class below has a local shim; remove the shim when upstream adds the class. Classes outside
  `java.base`/`java.logging` (java.sql, javax.naming, javax.transaction, XML, AWT) are probably out of scope
  upstream and are listed only for completeness.

**`java.lang`:**
- `StrictMath`. The partial shim is `core/java/lang/StrictMath.scala` (TODO at `:12`).
- `Integer.parseInt(CharSequence, int, int, int)` and `Long.parseLong(CharSequence, int, int, int)`.
  Workaround: `core/java/sql/SqlDateTimeSupport.scala:109-110`.
- `System.setProperties`. Workaround: `ptests/.native/src/test/scala/tests/PlatformTestAccess.scala:57-70`.
- `System.console()` and `java.io.Console`. Workaround: `drv/ssl/LibPQFactory.scala:267-290`, which sets
  `consoleAvailable = false`.
- `Runtime.maxMemory` (fails at run time). The driver uses `ManagementFactory`, as pgjdbc does.
- `SecurityManager`, and in `java.security` `AccessController` and `PrivilegedExceptionAction`. These are
  deprecated in the JDK, so they are low priority; the workarounds are in `drv/Driver.scala` and
  `drv/jdbc/PgConnection.scala`.
- `java.security.Permission` and `BasicPermission` (found 2026-11-26, ISS-293). Without them `java.sql.SQLPermission`
  can't be shimmed, so code that references it doesn't link on Native (`TODO.md`). The driver keeps its two
  permissions by name in `drv/jdbc/PgConnection.scala`. Not in the `sn-16` reproducer.

**`java.util`:** `Timer`, `TimerTask`, `Calendar`, `GregorianCalendar`, `EventObject`, `EventListener`.
Shims: `core/java/util/`.

**`java.util.logging`** (module `java.logging`): the whole package, including `Logger`, `Level`, `LogManager`,
`Handler`, `StreamHandler`, `ConsoleHandler`, `Formatter`, `SimpleFormatter`, `LogRecord`, `Filter` and
`ErrorManager`. Shims: `core/java/util/logging/`.

**`java.io`:** `ObjectInputStream` and `ObjectOutputStream`. The shims throw; serialization is deliberately not
emulated.

**`java.net`:**
- `URL`. javalib's own `URI.toURL()` and `File.toURL()` reference it and fail to link with
  `Unknown constructor java.net.URL(java.lang.String)`.
- `IDN`.
- Shims: `pg/java/net/`.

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
- `java.sql.*` and `javax.sql.*` (the core module, about 30 files, plus `rowset.serial.*`);
- `javax.naming.*` (including `ldap.{LdapName, Rdn}`);
- `javax.transaction.xa.*`;
- `javax.xml.transform.*` and `org.w3c.dom.Node` (stubs);
- `java.awt.Point`.

---

## 4. Scala Native nativelib, toolchain and test runner 0.5.12

### 4.1 No `Class.asSubclass` [R][S] [F-main]

- **Status (2026-12-20):** [#5341](https://github.com/scala-native/scala-native/issues/5341) closed: fixed on main by [#5406](https://github.com/scala-native/scala-native/pull/5406); still reproduces on 0.5.13. Keep the workaround until a release after 0.5.13 ships it.

- **Repro:** [`sn-17-class-assubclass`](upstream-issues/sn-17-class-assubclass/). Linking fails with
  `Unknown method java.lang.Class.asSubclass(java.lang.Class)`. It is trivial to add (`isAssignableFrom` plus a cast).
- **Workaround:** `drv/util/ClassUtils.scala:44-46`, used at `drv/jdbc/PgConnection.scala:910` and `:1999`,
  and at `drv/util/ObjectFactory.scala:85`.
- **Removal:** call `asSubclass` directly.

### 4.2 Arrays: reference arrays carry no component type, and `getName` is not JVM-style [R][S]

- **Status (2026-12-20):** tracked by [#4845](https://github.com/scala-native/scala-native/issues/4845) (open, not filed by us); still reproduces on 0.5.13.

This is a known design limitation, listed so it can be raised.

- **Repro:** [`sn-18-array-class-names`](upstream-issues/sn-18-array-class-names/).
  - `Array[String]` reports component type `Object`.
  - `Array[Byte].getName` is `scala.scalanative.runtime.ByteArray`, not `[B`.
  - `Array[String].getName` is `...ObjectArray`.
  - `classOf[Array[String]] eq classOf[Array[Object]]` is true.
  - `Array[Byte].getComponentType` is correct.
- **Evidence:** `runtime/Class.scala:41-55`.
- **Workaround:**
  - `drv/jdbc/ArrayEncoding.scala:1079-1330` (element-type inference);
  - `drv/jdbc/PgPreparedStatement.scala:748-760` and `:1665-1669`;
  - `drv/jdbc/PgConnection.scala:1543-1547`;
  - test gates `TestUtil.referenceArrayTypesErased` and `PlatformTestAccess.jvmClassName`;
  - the proposal in `docs/ARRAYS.md` section 9.
- **Cheap separate fix:** JVM names for the 8 primitive array classes.

### 4.3 No reflection on fields, constructors or methods, no dynamic proxies (no field updaters before 0.5.13) [R][S]

- **Status (2026-12-20):** not filed (by design). 0.5.13 implements `Atomic*FieldUpdater` ([#5037](https://github.com/scala-native/scala-native/pull/5037)) and `VarHandle` ([#5093](https://github.com/scala-native/scala-native/pull/5093)), so the field-updater part no longer applies; the updater workarounds in `PgStatement` and `QueryExecutorCloseAction` could go back to pgjdbc's code. The rest still reproduces.

This is by design and should not be filed as a bug. Consider a feature request for compile-time-registered
constructors.

- **Repro:** [`sn-19-no-member-reflection`](upstream-issues/sn-19-no-member-reflection/). Seven unreachable
  symbols, including:
  - `Class.getConstructor` and `getDeclaredField`;
  - `Proxy.newProxyInstance`;
  - `AtomicReferenceFieldUpdater.newUpdater`;
  - the types `InvocationHandler`, `Constructor` and `Field`.
- **Workarounds (driver):**
  - `drv/util/ObjectFactory.scala:65-98`
  - `drv/jdbc/PgConnection.scala:270-290`
  - `drv/core/v3/ConnectionFactoryImpl.scala:538-560`
  - `drv/core/Oid.scala:90-92`
  - `drv/jdbc/TimestampUtils.scala:1569-1579`
  - `drv/jdbc/EscapedFunctions.scala:114-127`
  - `drv/jdbc/EscapedFunctions2.scala:24-47`
  - `drv/core/Parser.scala:1750-1753`
  - hand-written proxies in `drv/ds/PGPooledConnection.scala`
  - updaters in `drv/jdbc/PgStatement.scala:67-130` and `drv/core/QueryExecutorCloseAction.scala:20-26`
- **Workarounds (tests):**
  - `NativeTestAccess` objects
  - `AdaptiveFetchCacheTestAccess`
  - `HostStatusTrackerAccess`
  - `SimpleQueryTestAccess`
  - the `PublicIntConstants` and `BeanIntrospection` macros

### 4.4 (merged into 4.6b)

### 4.5 Test output bypasses sbt logging, so the sbt thin client (sbtn) shows none of it [R][S] [F]

- **Status (2026-12-20):** [#5343](https://github.com/scala-native/scala-native/issues/5343) closed: fixed in 0.5.13 by [#5042](https://github.com/scala-native/scala-native/pull/5042); test output now reaches `sbtn`. The XML-report workaround is no longer needed.

- **Repro:** [`sn-21-test-runner-output`](upstream-issues/sn-21-test-runner-output/). One munit suite is shared by
  a JVM project and a Native project.
  - `sbtn jvm/test` shows the test's stdout and stderr marker lines and munit's report.
  - `sbtn nat/test` shows only `Passed: Total 1`. munit's own per-suite report lines are missing too.
- **Evidence:** test-runner `scala/scalanative/testinterface/ProcessRunner.scala:29-36` starts the test binary
  with `ProcessBuilder(...).inheritIO()`, so its output goes to the sbt server's file descriptors, not to the
  sbt logger.
- **Workaround:** read `ptests/.native/target/test-reports/TEST-*.xml`, or write debug output to a file.

### 4.6 Code type-checks against the JDK but links against javalib; an override of a JDK-only member hijacks dispatch [R] [F]

- **Status (2026-12-20):** [#5325](https://github.com/scala-native/scala-native/issues/5325) closed: fixed in 0.5.13 by [#5371](https://github.com/scala-native/scala-native/pull/5371). A virtual call the allocated class cannot answer is now a link error, so overriding a JDK-only member no longer hijacks dispatch. Type-checking against the JDK is unchanged, and 4.6b ([#5342](https://github.com/scala-native/scala-native/issues/5342)) was closed as a known limitation: the maintainers suggest putting `@EnableReflectiveInstantiation` on a trait with a non-JDK name.

This is the most important toolchain issue: it turns a missing member into silent wrong behaviour.

- **Repro:** [`sn-22-typecheck-jdk-link-javalib`](upstream-issues/sn-22-typecheck-jdk-link-javalib/).
  - `new java.util.Date(0L).getYear()` compiles, then fails to link with `Unknown method java.util.Date.getYear()`.
  - Add a subclass `D` with `override def getYear() = 1`. Now the program **links**, and `getYear` on a
    *plain* `Date` runs `D`'s override and returns 1 (the JVM returns 70).
  - A slight variation threw `UndefinedBehaviorError` instead.
- **Why it matters here:**
  - `core/java/sql/{Date,Time,Timestamp}.scala` override `getYear` and other JDK-only `java.util.Date` members
    (1.9).
  - `core/java/util/Calendar.scala:7-10`: `Calendar` and `GregorianCalendar` must share one file, or an
    incremental build type-checks one of them against the JDK class.
  - `core/niocharset/UTF_8.scala:84-86`: javalib's `ByteBuffer.pointer()` doesn't type-check.
- **Requests for upstream:**
  - a linker error when an override has no counterpart in the linked superclass;
  - or compiling against javalib signatures.

**4.6b. Consequence: reflective-instantiation registration lost on incremental compile** (formerly 4.4).
Repro: [`sn-20-reflective-instantiation-incremental`](upstream-issues/sn-20-reflective-instantiation-incremental/),
an sbt build with projects `plain` and `shadow`.
- The `plain` variant (annotated root `example.Base`) survives an incremental rebuild that changes only
  `Sub.scala`.
- The `shadow` variant, whose annotated root is the project's own `javax.net.SocketFactory`, loses
  `registerInstantiatableClass` in `Sub.nir` and is not found by `Reflect.lookupInstantiatableClass`.
- In the incremental run, scalac resolves `javax.net.SocketFactory` from the JDK, which has no annotation.
  The proof: a shadow lacking the JDK's abstract `createSocket` overloads makes the incremental compile demand
  the JDK's members.
- So this is not a separate plugin bug. File it as an example under 4.6.
- **Workaround:** the annotation is repeated on `drv/ssl/WrappedFactory.scala:15-18`,
  `drv/ssl/DbKeyStoreSocketFactory.scala:12-15` and `pg/javax/net/ssl/SSLSocketFactory.scala:13-16`.
  `tests/ObjectFactoryTests.scala` `BadObject` extends `PGobject` for the same reason.

### 4.7 ~~No public `Long` to `Ptr` conversion~~ [NR]

- **Repro:** [`sn-23-long-to-ptr`](upstream-issues/sn-23-long-to-ptr/). The public API exists in 0.5.12:
  `id.toSize.toPtr[Byte]` and `ptr.toLong`, from `scala.scalanative.unsafe.*`.
  - Caveat: id 0 arrives as a `null` `Ptr`, and `null.toLong` throws `NullPointerException`.
- **Not an upstream issue.** Local cleanup: `drv/internal/openssl/OpenSslSocket.scala:173` and `:505-516` can
  replace the internal `Intrinsics.castLongToRawPtr` and `castRawPtrToLong` calls with this API.

### 4.8 The linker accepts some missing instance methods and fails at run time [R] [F]

- **Status (2026-12-20):** [#5324](https://github.com/scala-native/scala-native/issues/5324) closed: fixed in 0.5.13 by [#5371](https://github.com/scala-native/scala-native/pull/5371); `Runtime.maxMemory()` and `ClassLoader.getResources` are now link errors (reproducer `sn-24`).

- **Found by:** `sn-13` and `sn-16`. `Runtime.maxMemory()` and `ClassLoader.getResources(String)` link without any
  error and throw `scala.scalanative.runtime.UndefinedBehaviorError` when called. Other missing members are
  reported at link time.
- Worth filing together with 4.6: a missing member should always be a link error.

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

- **Repro:** [`sc-01-macro-incremental`](upstream-issues/sc-01-macro-incremental/). On Scala 3.10.1 and 3.3.4,
  after the constant in a macro implementation changes, zinc recompiles the macro file and then the call site,
  which prints the new value. A variant where the macro lists a type's members while the type gains a member was
  recompiled correctly too.
- **Not filed.** The "run `clean` after changing this macro" comments in
  `ptests/.native/src/test/scala/tests/BeanIntrospection.scala:34` and `tests/PublicIntConstants.scala:17` have
  some other, unidentified cause. They are harmless; reword them as "if a stale expansion is suspected".

### 5.2 `declaredFields` is empty for a class loaded from TASTy until its members are completed [R]

- **Status (2026-12-20):** not filed; still reproduces on Scala 3.10.1, which is still the latest stable release (3.10.2 is at RC3).

- **Repro:** [`sc-02-declaredfields-tasty-object`](upstream-issues/sc-02-declaredfields-tasty-object/), with `lib`
  and `app` projects, on Scala 3.10.1 and 3.3.4.
  - `lib.Consts` (an object from another project, so loaded from TASTy) gives `declaredFields=[]`, while
    `declarations` lists `A` and `B`.
  - The same object compiled from source in the same run is fine.
  - Calling `declarations` first makes `declaredFields` correct.
  - Plain `val`s and `var`s are affected too, not only constants.
- **Workaround:** `tests/PublicIntConstants.scala:28-30` uses `declarations.filter(_.isValDef)`.

---

## 6. munit (1.0.0 used here, reproduced on 1.3.7)

### 6.1 An exception thrown inside an assertion's comparison loses all its frames [R][S]

- **Status (2026-12-20):** not filed; still reproduces on munit 1.3.7.

- **Repro:** [`mu-01-munit-trims-equals-frames`](upstream-issues/mu-01-munit-trims-equals-frames/). A user type's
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

- **Repro:** [`sjt-01-timezone`](upstream-issues/sjt-01-timezone/), on 2.11.0 with `scala-java-time-tzdb` and
  `TZ=Europe/Warsaw`.
  - `getTimeZone("Nonexistent/Zone")` throws `ZoneRulesException`; the JDK returns GMT.
  - `getTimeZone("Europe/Warsaw")` is a fixed-offset `SimpleTimeZone` (raw offset 1 h).
  - `getOffset`, `inDaylightTime`, `useDaylightTime` and `getDSTSavings` only produce linker *warnings*
    ("can't call ... on java.util.SimpleTimeZone"). The binary throws `UndefinedBehaviorError` at run time
    (compare 4.8). The JVM gives 2 h, `true`, `true` and 1 h.
- **Fixed in 2.11.0:** `java/util/SystemTimeZone.scala` reads `TZ`, `/etc/localtime` and `/etc/timezone`, so
  `getDefault` is correct when tzdb is on the classpath. Without tzdb it falls back to UTC silently. Our 2.6.0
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
    `core/org/virtuslab/jdbc/internal/SystemTimeZone.scala` (TODO at `:35`) detects the OS zone for them.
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

- **Status (2026-12-20):** not filed; 1.6.0 is still the latest release (main has only dependency updates); still reproduces with Scala Native 0.5.13.

- **Repro:** [`sjl-01-text-formats`](upstream-issues/sjl-01-text-formats/). All claims hold on 1.6.0.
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

- **Status (2026-12-20):** not filed; 1.6.0 is still the latest release; still reproduces with Scala Native 0.5.13.

- **Repro:** [`sjl-02-normalizer`](upstream-issues/sjl-02-normalizer/) on 1.6.0.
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
  `pg/javax/security/auth/x500/X500Principal.scala` call it instead of `java.text.Normalizer`, so the driver
  doesn't need a system libutf8proc either.
- **To report upstream:** the NUL truncation, the surrogate handling and the system library.
- **Removal:** call `java.text.Normalizer` again and delete our `Normalizer` and the bundled sources.

---

## 9. pgjdbc

### 9.1 `leakHandle` relies on a write-only private field staying reachable [R]

- **Status (2026-12-20):** not filed; pgjdbc 42.7.15 (latest, from Maven Central sources) has the same private field and no `reachabilityFence`.

- **Repro:** [`pg-01-leakhandle-field-dropped`](upstream-issues/pg-01-leakhandle-field-dropped/).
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
- **Workaround:** non-private `leakHandle` in `drv/jdbc/PgConnection.scala:308-314` and
  `drv/util/StreamWrapper.scala:32-38`. Keep it.
- The TODOs there say "fix upstream" and blame Scala Native. The real cause is scalac's Constructors phase
  (`transform/Constructors.scala:126-127`, by design). Reword both TODOs.

No functional pgjdbc bugs were found. The 34 `TODO`/`FIXME`/`XXX` markers in the driver and the 8 in the tests are
pgjdbc's own, copied verbatim (section 11).

---

## 10. Local cleanup found by the sweep (not upstream)

**Bugs and redundant code:**
- **`build.sbt`, core module `packageBin` mappings:** the filter
  `!path.endsWith(".class") || !path.endsWith(".tasty")` is always true, so it filters nothing. `&&` was
  probably intended.
- **`core/java/util/MissingResourceException.scala`:** redundant (2.3).
- **`core/java/util/Arrays.scala` and `ArraysJDK9Methods.scala`:** stale 0.5.8 copies (1.4).
- **`drv/jdbc/PgResultSet.scala:4127-4137`:** uses `Math.nextUp`/`nextDown`. pgjdbc's `StrictMath` calls could be
  restored now that the core `StrictMath` shim exists.
- **`drv/util/SharedTimer.scala:29-31` and `drv/util/LazyCleanerImpl.scala:114-115`:** `Thread.setContextClassLoader`
  exists in 0.5.12 (as a no-op), so pgjdbc's save/set/restore can be restored 1:1.
- **`drv/internal/openssl/OpenSslSocket.scala:173` and `:505-516`:** use the public `toSize.toPtr`/`toLong` instead
  of `Intrinsics` (4.7).
- **scala-java-time:** 2.11.0 can't be used on Scala 3.3 (see the version note at the top); 7.1 lists what to
  remove once a 3.3 release fixes `TimeZone`.

**Stale `// Scala Native:` comments (wrong for 0.5.12):**
- **`Class.forName` exists** (nativelib `Class.scala:222-233`), but these comments say it doesn't:
  - `drv/util/ClassUtils.scala:34`
  - `drv/util/PGobject.scala:17`
  - `drv/Driver.scala:440`
  - `drv/ds/common/BaseDataSource.scala:1955`
- **`Class.getClassLoader` exists**, but `drv/jdbc/PgConnection.scala:850`, `:899` and `:1988` say it doesn't.
- **`drv/ssl/SingleCertValidatingFactory.scala:52-54`:** says the context class loader is null. It is a
  `NativeClassLoader`, and the `getResourceAsStream` branch runs.
- **`drv/ds/PGPooledConnection.scala:674-678` and `:1070-1074`:** the core `java.sql.Connection` and `Statement`
  shims now have the JDK default bodies.
- **Describe 0.5.8 behaviour; update the text, keep the workarounds:**
  - `drv/util/LazyCleanerImpl.scala:45-50` and `:275-281` (1.8);
  - `drv/core/v3/QueryExecutorImpl.scala:4010` (1.7).
- **PLAN.md 2.3:** the header says "verified ... 0.5.8", and the `ReferenceQueue.remove` row should describe the
  `remaining == 0` hang (1.8).
- **`drv/jdbc/PgConnection.scala:313` and `drv/util/StreamWrapper.scala:37`:** blame the cause on scalac, not
  Scala Native (9.1).
- **`BeanIntrospection.scala:34` and `PublicIntConstants.scala:17`:** the "run clean after changing this macro"
  advice is unproven (5.1).

**Stale libpq-era text and stale docs/skills:**
- The GSS and SSPI stubs (`drv/gss/*`, `drv/sspi/*`) still say "libpq handles GSS/SSPI" (open issues
  ISS-059..078 and ISS-178..186).
- **Skills and README:**
  - `.claude/skills/arch-build/SKILL.md:64` says the driver depends on scala-native-libpq.
  - `migrate-class/SKILL.md` and `guide-verification/SKILL.md` describe `.ignored` files, which have been
    replaced by `native-enabled-suites.txt`.
  - README.md doesn't mention the PostgreSQL driver.
  - `.claude/hooks/pre-tool-use.sh:9-10` builds the hook as a JVM launcher, while the memory notes say
    `--native`.

**Test-side (shared sources):**
- `tests/XmlTests.scala:144-290` (all 16 tests) and `tests/GetObjectTests.scala:702-703` (`getXml`) are
  `.ignore`d in shared sources, so the JVM baseline doesn't run them either. Excluding them on Native only
  would suffice.

**Deliberate local hacks** (keep; listed so reviewers know they exist):

| Where | What | Why |
|---|---|---|
| `drv/Driver.scala:62-66`, `drv/core/v3/QueryExecutorImpl.scala:150-153`, `drv/ds/common/BaseDataSource.scala:48-51` | constructors touch the companion object | Scala companions initialize lazily; Java static initializers don't |
| `drv/util/PGobject.scala`, `drv/plugin/AuthenticationPlugin.scala`, `drv/xml/PGXmlFactoryFactory.scala`, `drv/sspi/ISSPIClient.scala` | `@EnableReflectiveInstantiation` roots | instantiation by class name |
| `drv/hostchooser/GlobalHostStatusTracker.scala`, `drv/core/v3/adaptivefetch/AdaptiveFetchCache.scala`, `drv/jdbc/PgResultSet.scala:132,161`, `drv/jdbc/PgPreparedStatement.scala:93` | fields widened to `private[pkg]` | tests can't reflect (4.3) |
| `drv/jdbc/EscapedFunctions.scala:114-127` | `getFunction` always returns null | **public API divergence** (4.3); the class is deprecated |
| `drv/jdbc/TimestampUtils.scala:1569-1579` | default-time-zone fast path disabled | needs field reflection; performance only |
| `drv/core/Oid.scala:90-92` | hand-written `ALL_OIDS` | no `getFields` |
| `drv/ds/common/BaseDataSource.scala:1680-1690` | copies fields instead of serializing | no object streams |
| `drv/util/OSUtil.scala`, `drv/jdbcurlresolver/PgPassParser.scala`, `drv/jdbcurlresolver/PgServiceConfParser.scala` | extra overloads taking an `Environment`; pgjdbc's signatures delegate with `Environment.system` | tests can't change what `System.getenv` returns on Native (no reflection; javalib's snapshot is immutable by design) (1.2) |
| `tests/LazyCleanerTests.scala:13-15, 109-112` | allocations in `@noinline` helpers | conservative stack scanning keeps frame-local objects alive (by design) |
| `drv/internal/openssl/KeySupport.scala:148, 268` | loads OpenSSL's `legacy` provider on "unsupported" errors | PBE-MD5-DES `.pk8` keys |
| `core/org/virtuslab/jdbc/internal/RulesTimeZone.scala:64` | proleptic Gregorian calendar before 1582 | simplification |
| `pg/java/security/KeyStore.scala`, `pg/javax/crypto/Cipher.scala`, `pg/javax/net/ssl/SSLSocket.scala` | PKCS#12 only, PBE decryption only, client-only TLS | docs/SSL.md section 8 decisions |
| `build.sbt` (tests and bench) | `withServiceProviders("java.sql.Driver" -> ...)`, OpenSSL linking options | **every downstream user needs the same settings** for `DriverManager`; document them in the README |
| `build.sbt` (sqlite and duckdb) | downloads the sqlite amalgamation and `duckdb.h` on every build, without a checksum; `Test / test := {}`; duckdb-tests hard-code `-rpath /usr/local/lib` | unrelated modules |
| `scala-native-jdbc-sqlite`, `scala-native-jdbc-duckdb` | about 290 JDBC methods each are `???` | they throw `NotImplementedError` instead of `SQLFeatureNotSupportedException` |
| `initdb/03-replicas.sh` | standbys under `/tmp`, lost on `docker compose restart` | simpler than pgjdbc's setup |

---

## 11. TODO inventory

**`TODO: fix upstream when proven correct`** (ours; each maps to an item above):

| Where | Item |
|---|---|
| `core/java/lang/StrictMath.scala:17` | 3 |
| `core/org/virtuslab/jdbc/internal/TimeZones.scala:28`, `RulesTimeZone.scala:21`, `SystemTimeZone.scala:35` | 7.1 |
| `shims/java/text/Format.scala:18`, `DateFormat.scala:23`, `SimpleDateFormat.scala:34` | 8.1 (tests only) |
| `pg/org/virtuslab/jdbc/postgres/internal/Normalizer.scala:27` | 8.2 |
| `drv/util/ExpressionProperties.scala:43` | 2.1 |
| `drv/util/ObjectFactory.scala:83` | 4.3 (by design, no upstream fix expected) |
| `drv/jdbc/PgConnection.scala:318`, `drv/util/StreamWrapper.scala:42` | 9.1 (cause is scalac or pgjdbc; reword) |

(Updated 2026-12-21: the rows for 1.3 to 1.8 went with their workarounds.)
| `tests/MultiHostsConnectionTests.scala:102` | 1.1 |

**Other local TODOs:**

| Where | Text |
|---|---|
| `drv/jdbc/PgResultSet.scala:3932`, `drv/jdbc/PgPreparedStatement.scala:576`, `drv/jdbc/PgConnection.scala:1483` | `TODO(slice: PgSQLXML/XML)`: ISS-247, ISS-257, ISS-243 |
| `drv/ssl/LibPQFactory.scala:269`, `docs/SSL.md:431` | real `/dev/tty` console prompt (TODO.md) |
| `tests/GetObjectTests.scala:702` | re-enable `getXml` with the XML slice |
| `scala-native-jdbc-duckdb/.../DuckDBStatement.scala:149, 155` | `getUpdateCount` and `getMoreResults` return constants |
| `TODO.md` | pGStreamSettings macOS flake; XML, XA and replication deferred; console prompt; `TestUtil.getURL(props)` partial port |

**Inherited verbatim from pgjdbc** (fine as they are):
- 34 markers in 21 driver files: `Driver`, `QueryExecutorImpl`, `ConnectionFactoryImpl`, `PgStatement`,
  `PgResultSet`, `PgPreparedStatement`, `TimestampUtils`, `TypeInfoCache`, `ArrayDecoding`, `BlobInputStream`
  and others.
- 8 in tests: `SetObject310Tests:289,297,337`, `GeneratedKeysTests:268`, `DateTests:68`, `GetObject310Tests:98`,
  `SslTests:115,125`.
- pgjdbc's `@Disabled` tests are ported as `.ignore`: `ParserTests:211` and `MiscTests:75`.

**Open re-scale issues:** 49. All are local and in deferred areas (GSS, SSPI, XA, XML/PgSQLXML, replication).
None tracks an upstream issue.
