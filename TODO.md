# TODO

Open follow-ups that are not tracked as re-scale issues. Remove an entry when it is done.

## Before the first release (0.1.0)

Release blockers and follow-ups that are not tracked elsewhere. Updated 2026-12-21: `0.1.0-SNAPSHOT` from `main`,
`origin` is `VirtusLab/scala-native-pgjdbc` (lolgab's repository is the `lolgab` remote).

- [x] JDK classes defined twice, by us and by scala-java-time / scala-java-locales (fixed 2026-12-22, upstream-issues/README.md
      4.9, 7.1, 8.1, 8.2). The published jars no longer define `TimeZone`, `SimpleTimeZone`, `Format`, `DateFormat`,
      `SimpleDateFormat` or `Normalizer`: the driver goes through `org.virtuslab.jdbc.internal.TimeZones` /
      `RulesTimeZone` and `org.virtuslab.jdbc.postgres.internal.Normalizer`; the JDK-accurate copies moved to
      `scala-native-jdbc-test-shims` (tests only). The default zone follows `TimeZone.getDefault()` (README).
      `downstream-check/` links an application with scala-java-time first; on 2026-12-22 it passed all its checks
      against PostgreSQL, and the full Native suite passed (11,366 passed, 0 failed); CI runs both.
- [x] 20 environment tests broken by Scala Native 0.5.14 (fixed 2026-12-22, upstream-issues/README.md 1.2): `getenv(name)` no
      longer reads the `getenv()` map our Native test helper edited. Instead of editing javalib's memory, the
      driver's environment readers (`OSUtil`, `PgPassParser`, `PgServiceConfParser`) got overloads taking an
      `org.virtuslab.jdbc.postgres.internal.Environment`, and the tests call them through
      `SystemStubs.withEnvironmentAndProperties { env => ... }`.
- [x] Shims that javalib now also defines (2026-12-21). javalib comes before this library on every user's
      classpath, so these shims were dead in users' builds; `ResourceBundle` (no `getBundle`, scala-native#5338)
      failed the link. Deleted: `Arrays`, `ArraysJDK9Methods`, `AclEntry*`, `niocharset.UTF_8` (fixed in 0.5.14),
      `EventObject`, `EventListener`, `Timer`, `TimerTask`, `URL`, `ResourceBundle`, `MissingResourceException`
      (javalib has them since 0.5.13/0.5.14). `GT` no longer calls `getBundle`; the logging shim uses
      `java.util.logging.ResourceBundles`. No shim class overlaps javalib 0.5.14 now; recheck on every Scala Native
      upgrade (compare the NIR file names in both jars).
- [x] **CI** (rewritten 2026-12-21, first runs 2026-12-26 and 2026-12-30, both green): PostgreSQL from `docker-compose.yml`, OpenSSL dev libraries, the
      driver module's tests and the pgjdbc suites on Native; publishing on `main` (snapshot) and `v*` tags.
- [x] **Release mechanics** (2026-12-30: `0.1.0-SNAPSHOT` published from `main`; `downstream-check`'s application and
      one built from the README's scala-cli lines work against it). Sonatype Central namespace `org.virtuslab` and the secrets `PGP_PASSPHRASE`,
      `PGP_SECRET`, `SONATYPE_USERNAME`, `SONATYPE_PASSWORD` in `VirtusLab/scala-native-pgjdbc`; enable SNAPSHOT
      publishing for the namespace in the Central Portal. The release itself is the tag `v0.1.0`.
- [ ] **After tagging `v0.1.0`:** raise the snapshot version in `build.sbt` (`0.1.0-SNAPSHOT`), or `main` keeps
      publishing snapshots of a version that is already released.
- [x] **S0 findings of the translation review** (2026-12-23, `.rescale/manual-review/SUMMARY.md`; scope agreed the same day):
  - [x] **Port the parts of `PgSQLXML` that need no XML parser:** the state machine (`free`, `checkFreed`, `initialize`,
        `ensureInitialized`), `getString`/`setString`, the binary and character streams, `StreamSource`/`StreamResult`
        (the `javax.xml.transform.stream` stubs need real accessors). DOM, SAX and StAX, including `getSource(null)` and
        `setResult(null)` (DOM by default), throw a clear "not supported" error with a `// Scala Native:` comment.
        Restore the pgjdbc lines in `PgConnection.makeSQLXML` (ISS-243), `PgResultSet.getSQLXML` (ISS-247) and
        `PgPreparedStatement.setObject` (ISS-257).
  - [x] **Enable the `XmlTests` that need no parser** (candidates: `testUpdateRS`, `testFree`, `testGetObject`, `testSet`,
        `testSetNull`, `testEmpty`, `testDoubleSet`), and `GetObjectTests.getXml` if it needs none either. The suite calls
        `TransformerFactory.newInstance()`, which throws on Native, in its constructor: make that lazy. Give each test
        that stays ignored a comment with the reason.
  - [x] **Port `PgSQLXMLTest`** (`org/postgresql/jdbc`, no port today): `setCharacterStream` needs no parser and must run;
        port its six XXE tests ignored, with the reason (they need an XML parser).
  - [x] **`xml.NullErrorHandler`: make the three methods do nothing**, as in pgjdbc; they throw now (S2 finding).
  - [x] **Remove the false libpq claims from `gss.*` and `sspi.*`** (8 files). `MakeGSS` and `SSPIClient` tell users that
        libpq handles the authentication; say that GSSAPI / SSPI is not supported on Scala Native. The feature itself
        stays out of 0.1.0: it needs Kerberos library bindings, `org.ietf.jgss` and JAAS shims, and a KDC to test with.
  - [x] **README and issues:** `setSQLXML` does not throw (it works with any `SQLXML`); describe what is supported after
        the port. Re-check ISS-063..ISS-066 (`GSSOutputStream` looks fully ported now) and close them if stale.
- [x] **S1 findings of the translation review** (2026-12-23, `.rescale/manual-review/SUMMARY.md`; each checked against the
      code, scope agreed the same day):
  - [x] **`core.ServerVersion.parseServerVersionStr` accepts malformed versions.** `"90401abc"` and `"90401."` must throw
        `NumberFormatException` (the "whole string consumed" check is missing), and `"9."` / `"9.x"` must give 90000, not
        0 (pgjdbc counts the part after the dot even when it is empty). Follow pgjdbc's loop; add these inputs to
        `ServerVersionParseTests`.
  - [x] **`DriverTests`: restore pgjdbc's `verifyUrl`**, which checks the parsed host, port and database, not only
        `acceptsURL` (`Driver.parseURL` is public; the "internal" comment is wrong). Add the missing cases: the 10
        accepted service URLs and 1 rejected one (they need `pg_service/pgservicefileProps.conf`),
        `127.0.0.1:5433/hidden?port=7777`, and the rejected `///?service=my data#base%1`.
  - [x] **Boxed numbers in tests:** munit's `assertEquals` uses Scala `==`, so `Long(127)` equals `Integer(127)` and a
        wrong type from `getObject` passes. Add a helper that compares with `equals`; use it in `PreparedStatementTests`
        (`checkInfinityLiterals`, `checkNaNParams`, `testSetFloatInteger`, `testSetTinyIntFloat`,
        `testSetSmallIntFloat`, `testSetBooleanDouble`) and wherever other suites compare boxed numbers
        (`GetObjectTests`, `ArrayTests`; check the rest).
  - [x] **`ParameterStatusTests` compares `application_name` with itself** (3 tests). Connect with
        `ApplicationName=Driver Tests` and expect that value (see also the `TestUtil.getURL` item below).
  - [x] **`ParameterMetaDataTests`: run in both `BinaryMode`s**, as pgjdbc does.
  - [x] **Restore skip conditions:** not in simple query mode for `ServerPreparedStmtTests`, `ParameterMetaDataTests`,
        `BinaryTests` and `StringTypeParameterTests` (`testVarcharAsEnum`, `testMultipleEnumBinds`); server >= 9.4 for
        `ConnectionValidTimeoutTests`; server >= 8.4 for the `date` cases of `GetObject310InfinityTests`. From S2:
        `assumeCallableStatementsSupported` for `CallableStmtTests` and `ProcedureTransactionTests`; not in simple query
        mode for the `getObject(4)` check of `TypesTests.testPreparedBoolean`; server >= 8.3 for `UUIDTests`.
  - [x] **`findColumn` in `ColumnSanitiserEnabledTests` and `ColumnSanitiserDisabledTests`:** fail when the query returns
        no rows, as pgjdbc does.
  - [x] **`core.Encoding`:** restore the null-charset `NullPointerException` and the FINEST log line in the constructor;
        make `encoding` and `fastASCIINumbers` private.
  - [x] **Comments:** mark the extra `passed > 0` check in `QuotationTests` as ours; `GetObjectTests.getMoney` says it is
        disabled but runs (pgjdbc disables it as locale-dependent): keep it running and say so.
- [x] **S2 findings of the translation review** (2026-12-23, `.rescale/manual-review/SUMMARY.md`; scope agreed the same
      day; the overlapping ones are in the S0 and S1 items above):
  - [x] **`PSQLException`: make the primary constructor `(String, String, Throwable)` private.** pgjdbc has no such
        constructor, and it makes `new PSQLException("msg", null, cause)` an ambiguous overload in Scala.
  - [x] **Restore pgjdbc's package-private visibility** (hiding these after the release would break compatibility):
        `private[core]` `CallableQueryKey`; `private[v3]` `Portal`, `ExecuteRequest`, `V3ParameterList`,
        `ScramAuthenticator`, `CompositeQuery`, `CompositeParameterList`, `ChannelBinding`,
        `AuthenticationPluginManager`; `private[util]` `TempFileHolder`; `private[jdbc]` `QueryExecutorTimeZoneProvider`.
        Members: `Tuple.data`, `CopyManager.DEFAULT_BUFFER_SIZE`, `ServerErrorMessage.getNonSensitiveErrorMessage`
        (`CopyOperationImpl.handleCommandStatus`, also listed by the review, is public in pgjdbc: unchanged).
  - [x] **`PGPropertyMaxResultBufferParser`: fix the logger name**, which ends in `$` (`classOf[X.type].getName`).
  - [x] **`PGEnvironment`: restore the duplicate-name check** (`PROPS_BY_NAME`), as `PGProperty` has.
  - [x] **`PGPooledConnection`: update the two stale comments** saying that the `java.sql.Connection` and `Statement`
        shims have no JDK default bodies; they have them now.
  - [x] **`DatabaseMetaDataTests`:** read every column that pgjdbc's `getUDT*` tests read, so that a missing column fails;
        pass an `Integer` array, not an `Object` array, in `arrayTypeInfo`.
  - [x] **`SingleCertValidatingFactoryTests.testConnect`:** move the "expected exception" `fail` out of the `try`, whose
        `catch` wraps munit's exception in a `RuntimeException`.
  - [x] **Comments:** mark our intentional differences: `PGbytea.toPGLiteral` (the `''` fixes pgjdbc's message, which
        prints `Cant convert {0} to {1} literal`) and `CopyLargeFileTests` (rethrows failures that pgjdbc swallows).
- [x] **S3 findings of the translation review** (2026-12-23, `.rescale/manual-review/SUMMARY.md`; scope agreed the same
      day). Mostly workarounds and comments written for Scala Native 0.5.8-0.5.12 that 0.5.14 made obsolete (checked
      against its sources; upstream-issues/README.md section 10 lists some of them):
  - [x] **`LibPQFactory.ConsoleCallbackHandler`: restore pgjdbc's console prompt.** `System.console()` and
        `java.io.Console` exist since 0.5.14; the port hard-codes "Console is not available". Update README.md
        ("Differences", TLS) and `docs/SSL.md` (5.7, 5.9, 8.3).
  - [x] **`Driver`: load `org/postgresql/driverconfig.properties` again.** Our `getResources` always returns an empty
        enumeration, so the file is silently ignored; call `cl.getResources(name)` as pgjdbc does (upstream-issues/README.md 2.4).
        Add a test.
  - [x] **`PGmoney.isNull` cannot be set**, although it is a public field in pgjdbc: add `isNull_=`, as `PGpoint` has.
  - [x] **Remove obsolete workarounds:** `ExpressionProperties.getRawPropertyValue` (call `super.getProperty(key)`);
        `ClassUtils.asSubclass` (use `Class.asSubclass`); `PgResultSet`'s `Math.nextUp`/`nextDown` (use `StrictMath`, our
        shim has them). Tests (change approved 2026-12-23): `MultiHostsConnectionTests.sortedList` (compare the sets
        directly); `PlatformTestAccess.setSystemProperties` (call `System.setProperties`).
  - [x] **Correct stale `// Scala Native:` comments:** `Class.forName` exists (`ClassUtils`, `PGobject`, `Driver`,
        `BaseDataSource`), and so do `Class.getClassLoader` and `Class.asSubclass` (`PgConnection`), the context class
        loader (`SharedTimer`, `LazyCleanerImpl`, `SingleCertValidatingFactory`), `Atomic*FieldUpdater` (`PgStatement`;
        keep the code) and `java.security.Permission` (`PgConnection`, README.md; `BasicPermission` is still missing).
        Still true but citing old versions: `ObjectFactory`, `TestUtil.NoTypedReferenceArrays`, the `StrictMath` shim.
  - [x] **README "Differences":** array element types are inferred from the elements (an empty or all-null `String[]` is
        sent without a type, `docs/ARRAYS.md`); Java object serialization is not available.
- [x] **pgjdbc tests without a port** (review of the 30 unmatched test files, 2026-12-23; scope agreed the same day).
      Condensed versions of the tests below ran on Native (0.5.14, PostgreSQL 16): all passed except
      `SocketFactoryTestSuite`.
  - [x] **Port the 48 missing tests:** `DatabaseMetaDataTest` of jdbc3 (2), jdbc4 (26) and jdbc42 (12; our
        `DatabaseMetaDataTests` covers only the jdbc2 one); jdbc42 `PreparedStatementTest` (5, simple query mode);
        `V3ParameterListTests`, `TestACL` and `SocketFactoryTestSuite` with its `CustomSocketFactory` (1 each).
  - [x] **Classes named in `socketFactory`, `sslhostnameverifier` and `sslpasswordcallback` need
        `@EnableReflectiveInstantiation` on the user's class;** without it the connection fails with
        `ClassNotFoundException`. User code compiles against the JDK's `SocketFactory`, `HostnameVerifier` and
        `CallbackHandler`, which lack our shims' annotation (known upstream limitation, upstream-issues/README.md 4.6b).
        `sslfactory` classes that extend `SSLSocketFactory` directly are probably affected too (not tested);
        `AuthenticationPlugin` and `PGobject` subclasses are not. Document it in README.md ("Differences"), say
        so in the error that `ObjectFactory` reports for an unregistered class, and check whether it also explains the
        lost registrations in `docs/SSL.md` 10.3. `SocketFactoryTestSuite` needs the annotation, with a
        `// Scala Native:` comment.
  - [x] **Port the 70 replication tests:** `LogSequenceNumberTest` (15, no server needed), `CopyBothResponseTest` (4),
        `LogicalReplicationStatusTest` (11), `LogicalReplicationTest` (17), `ReplicationSlotTest` (13; 2 apply only to
        PostgreSQL before 10), `PhysicalReplicationTest` (6), `ReplicationConnectionTest` (4). First give the test server
        (`docker-compose.yml`, `docker/pg_hba.conf`) `wal_level=logical`, replication connections over TCP for the
        privileged user and a `test_2` database; `test_decoding` is in the `postgres` image. Then drop "not tested yet"
        and "experimental" from README.md, and re-check and close ISS-135..ISS-138 if stale.
  - [x] **Correct the records:** `PGJDBC_TESTS_TO_MIGRATE.md` marks the jdbc3, jdbc4 and jdbc42 `DatabaseMetaDataTest` and
        the jdbc42 `PreparedStatementTest` as DONE; README.md does not say that `org.postgresql.osgi` is not ported.
  - Not planned, their features are out of scope: `PGDataSourceFactoryTest` (OSGi), `SSPITest`, `GSSStreamTest` (needs
    `org.ietf.jgss`; its round trip passed with stand-in types).
- [x] Version: `0.1.0-SNAPSHOT` until the `v0.1.0` tag, `versionScheme` early-semver (2026-12-21).
- [x] OpenSSL linking for users: documented in the README (a library cannot ship `-L` paths: `@link` and the
      `scala-native.properties` descriptor only add `-l` names, defines and compile options; Scala Native 0.5.14
      searches `/opt/homebrew/lib` and `/usr/local/lib` by default, and `SCALANATIVE_LIB_DIRS` overrides that).
- [x] README (2026-12-21): coordinates, native libraries, driver registration, differences from pgjdbc.
- [x] `ConnectionTests.pGStreamSettings` on Linux: filed as scala-native#5826 (still in 0.5.14); the test is marked
      expected to fail on Scala Native on Linux. Remove the marker when the fix is released.
- Performance does not gate 0.1.0 (decided 2026-12-21); see "Remaining performance work" below.
- [ ] **Remaining performance work** (Linux session of 2026-12-25, Scala Native 0.5.14,
      `docs/benchmark-results/2026-12-25-linux.md`: 1.23× the JVM end to end, 1.56× in the CPU suite, 99 of 166 rows
      above the 1.1× target).
  - [x] **Regression: reading `timestamptz` columns**, 30% slower in binary and 14% in text than on 2026-12-06 (1.29 →
        1.58× and 1.45 → 1.56×). Since e7584e4 `Calendar.setTimeZone`, which `getTimestamp` calls for every row,
        looked the default zone up in tzdb; it is now looked up only when the calendar computes something. On the Mac
        (fastest of 105 samples, busy machine): binary 342 → 273 µs, text 594 → 530 µs per 1000 rows.
        Confirmed on Linux (`docs/benchmark-results/2026-12-26-linux-timestamptz.md`): 1.24× and 1.38×.
  - [x] The same lookup per value for `timestamp` and `date` columns (f209448): 18-24% faster on Linux where the
        calendar computes (`docs/benchmark-results/2026-12-26-linux-zoned.md`).
  - [x] Calendar arithmetic for `timestamp` and `date` columns in a default zone with daylight saving time (b3d68af):
        binary 1.85 → 1.13× and 1.99 → 1.18×, text 1.69 → 1.59× and 1.84 → 1.62× (same document).
  - [ ] Text `timestamp` and `date` in such a zone are still about 1.6× the JVM (1.35× in UTC): they are composed through
        `Calendar` fields. No caches in the driver.
  - [ ] Fixable in our code: SQL parsing (2.2–3.2×), timestamp and `LocalDateTime` to text (3.1× and 2.3×), MD5 auth
        (2.2×), `Bytea.encodeHex` (18–26% slower than on 2026-12-06, still faster than the JVM).
  - [ ] Scala Native's: `Notify` 5.5–6× on Linux (socket timeout, upstream-issues/README.md 2.9, `sn-27`, not filed), UTF-8 encoding
        of CJK text (about 10×), `BigDecimal` from text (3.2×).
- [x] **Repository cleanup before merging.** Done 2026-12-26: the analysis scripts and their outputs, the coverage
      project, the test lists, `MIGRATION.md`, the old `pgjdbc-dev db` tables and the notes of the translation review
      (`.rescale/manual-review/`), `PLAN.md` and `GC_STALL.md` are deleted; all are in git history at `994fd6d`.
      `UPSTREAM.md` is now `upstream-issues/README.md`, checked against the code and Scala Native 0.5.14.

## Workarounds fixed upstream (2026-12-21)

- [x] **`MultiHostsConnectionTests` compares sorted lists** (`sortedList`, a `// Scala Native:` TODO) because
      `HashSet.containsAll`/`equals` threw in javalib 0.5.12 (scala-native#5327). Fixed in 0.5.13: compare the sets
      directly as pgjdbc does. Approved 2026-12-23, see the S3 findings item above.
- [ ] **Test comments that describe removed shims** (test changes; need approval):
      `LazyCleanerShimTest` ("WeakReference nodes, poll + timed wait": the cleaner uses `PhantomReference` and
      `queue.remove` again since 2026-12-20), `Utf8ShimTest`, `ArraysShimTest`, `TimerShimTest` (they now test
      javalib's classes, not shims). Rename or reword them.
- [ ] **Leftovers of workarounds whose upstream fix is released** (upstream-issues/README.md section 10): the `clone`
      overrides in `java.sql.Date`, `Time` and `Timestamp` (1.9), the `AtomicReference`/`AtomicInteger` fields in place of
      field updaters (4.3), and `SqlDateTimeSupport.parseInt` (3).

## Found during Slice 5 (2026-11-17)

- [ ] **Flaky `ConnectionTests.pGStreamSettings` on macOS 27.2: kernel race, not a port bug.** About 1 in 50 runs,
      the copied `PGStream`'s `getReceiveBufferSize()` returns 263360 instead of 2048. Root cause (2026-11-17), reproduced with
      plain Python sockets, independent of Scala Native and of the driver: on macOS 27.2 a TCP socket's `SO_RCVBUF` set right
      after `connect()` is overwritten asynchronously by receive-buffer auto-tuning (`net.inet.tcp.doautorcvbuf=1`) within
      about 20 ms, to 263360. That happened to 70-80% of loopback connections, with blocking and non-blocking connects, against
      PostgreSQL behind Colima and against a plain local listener alike. A value set again after that sticks, and a socket that
      has already carried traffic keeps it (the old stream reads 2048 every time). The test reads the value back microseconds
      after pgjdbc's `PGStream(PGStream, int)` sets it, so it only loses the race occasionally (35/2000 in the same sequence in
      Python). Our port matches pgjdbc line by line, and pgjdbc on the JVM issues the same syscalls, so it is exposed the same
      way. Open: decide whether to leave it (pgjdbc behaviour), report it to Apple, or confirm with
      `sudo sysctl net.inet.tcp.doautorcvbuf=0` that disabling auto-tuning removes it. Probes:
      `rcvloop.py`/`rcvloop2.py`/`rcvloop3.py` in the session scratchpad (not kept).

## Deferred scope (decided 2026-11-18)

- [ ] **XML that needs a parser is unsupported on Scala Native.** The DOM, SAX and StAX sources and results of
      `jdbc.PgSQLXML` and `xml.*` (`DefaultPGXmlFactoryFactory`, `LegacyInsecurePGXmlFactoryFactory`,
      `EmptyStringEntityResolver`) need `javax.xml.parsers`, `javax.xml.stream`, `org.xml.sax` and a transformer, none of
      which exist on Scala Native. Ignored for this reason: 9 `XmlTests` and 6 `PgSQLXMLTests`. Open issues:
      ISS-205..ISS-209. To do: decide between shimming the JAXP/SAX/StAX surface pgjdbc touches and binding libxml2.
- [x] **Replication is ported but its tests are not.** `replication.*` and `core.v3.replication.*` passed condensed
      versions of pgjdbc's tests on 2026-12-23. Porting the tests moved to 0.1.0, see "pgjdbc tests without a port" above.

- [ ] **`java.sql.SQLPermission` is not shimmed** (2026-11-26, ISS-293; to decide). It extends
      `java.security.BasicPermission`, and javalib has no `java.security.Permission` classes; the Security Manager that
      uses them is removed from the JDK too. Code that references the class does not link on Native. The driver keeps
      its two permissions by name (`PgConnection`, marked `// Scala Native:`).

## Found during the SSL slice (2026-11-18)

- [ ] **`TestUtil.getURL(props)` is not a full port of pgjdbc's `TestUtil.getURL(Properties)`.** Ours takes host, port and
      database from `test.url.PGHOST/PGPORT/PGDBNAME` (enough for `SslTests`, the only caller of `setTestUrlProperty`) and
      keeps the query string of `PG_TEST_URL`. pgjdbc (`vendor/pgjdbc/testkit/.../TestUtil.java:114`) also (1) starts
      the query string with `ApplicationName=Driver Tests` and (2) appends every other `test.url.<name>` property as a
      URL-encoded `&name=value` parameter. Port both when a test needs them, or for parity (check that
      `ApplicationName` does not break tests that assert it).
