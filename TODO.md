# TODO

Open follow-ups that are not tracked as re-scale issues. Remove an entry when it is done.

## Before the first release (2026-11-26)

Release blockers that are not tracked elsewhere.

- [ ] **CI does not run the Postgres driver.** `.github/workflows/ci.yml` runs `sbt test` on Java 11 without a
      PostgreSQL server, so the Postgres test modules would fail there. To do: Temurin 21; a PostgreSQL service set up
      like `docker-compose.yml`/`initdb/` (two hot standbys on 5433/5434, `hstore`, TLS certificates,
      `max_prepared_transactions=64`); OpenSSL 3 development libraries; Native tests of the driver (JVM tests in CI are
      fine there, they run against pgjdbc). sbt needs a 6 GB heap to link the Native test binary (the local
      `.jvmopts`: `-Xmx6G -Xss4M`); with the 1 GB default the link runs out of memory.
- [ ] **One Native test fails on Linux: `ConnectionTests.pGStreamSettings`** (first Linux run 2026-11-26: Arch x86_64,
      OpenSSL 4.1, Scala Native 0.5.13: 11399 tests, 1 failed, 33 skipped, 3 ignored). `getReceiveBufferSize()` returns
      8192 after `setReceiveBufferSize(2048)`. Linux doubles `SO_RCVBUF`/`SO_SNDBUF` internally and the JDK halves what
      `getsockopt` returns (the JDK reports 2048 on the same machine); javalib 0.5.13 (`AbstractPlainSocketImpl.getOption`)
      returns the raw value. A javalib divergence: report upstream, and decide how the test treats Linux meanwhile.
- [ ] **Publishing settings.** The root project aggregates `scala-native-libpq` without `noPublishSettings`, so
      `sbt ci-release` would publish the legacy libpq bindings (only the benchmark baseline uses them). Decide the
      `versionScheme` (commented out in `build.sbt`) and the first version number.
- [ ] **OpenSSL linking in users' builds.** `opensslLinkingOptions` (the pkg-config / Homebrew `openssl@3` library path)
      is set only in this build's `nativeConfig`, which does not reach downstream projects; on macOS a user's link fails
      unless they add `-L$(brew --prefix openssl@3)/lib` themselves. To do: document it in the README, or find a
      mechanism that carries the path to users.
- [ ] **README.** It covers SQLite and DuckDB only. Add the Postgres driver: coordinates, the OpenSSL requirement, the
      tzdb dependency, and what is unsupported on Native (next entry).
- [ ] **Document what is unsupported on Native.** XML (`SQLXML`, above); replication (ported, untested: mark it
      experimental or disable it); GSS/Kerberos and SSPI (open "explicit scope decisions" in `PLAN.md`); translated error
      messages (`translation.messages_*` not ported: English only); no console prompt for an SSL key password (above);
      PKCS#12 key stores only, no JKS (`docs/SSL.md`).
- [ ] **Remaining performance work** (session 20261125-203513, Scala Native 0.5.13: 1.55× the JVM overall, 88 of 160
      rows above the 1.1× target). Round trips, writes and concurrency are at 1.02–1.11×. Fixable in our code: numeric
      text coding (4.5–4.9×), timestamp and java.time text coding (2.7–3×), MD5 auth (2.8×), SQL parsing (2.1–2.5×),
      `Decode.dateBin` (2.5×). UTF-8 (11–147×) is a Scala Native javalib problem and is reported upstream only.
      Decide whether 1.1× gates the first release.
- [ ] **Release mechanics.** Merge `postgres` into `main`. The repository, the `com.github.lolgab` coordinates, the
      Sonatype/PGP secrets and the release tags belong to the repository owner, who publishes.
- [ ] **Repository cleanup before merging.** Analysis leftovers at the top level (`*.sc` scripts, `clusters.json`,
      `type-tests.json`, `pgjdbc-deps.dot`, `*.lst`, `migration-plan.json`, `tmp/`, `PGJDBC_TESTS_TO_MIGRATE.md`,
      `ALL_PGJDBC_TESTS.md`); decide what stays. Update `PLAN.md`, whose "Next slices" table still lists done work as future.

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

- [ ] **XML is temporarily unsupported on Scala Native.** `jdbc.PgSQLXML` and `xml.*` (`DefaultPGXmlFactoryFactory`,
      `LegacyInsecurePGXmlFactoryFactory`, `EmptyStringEntityResolver`, `NullErrorHandler`) need `javax.xml.parsers`,
      `javax.xml.transform` (+ `dom`/`sax`/`stax`/`stream`), `javax.xml.stream` and `org.xml.sax`, none of which exist in
      Scala Native javalib 0.5.12. Disabled: `XmlTests` (whole suite) and `GetObjectTests.getXml` (kept `.ignore` with a
      TODO; the other 41 `GetObjectTests` run on Native). Open issues: ISS-116, ISS-117, ISS-205..ISS-210. To do: decide
      between shimming the JAXP/SAX/StAX surface pgjdbc touches (a parser and an identity transformer at least) and binding a
      C library (libxml2), then port and enable both.
- [ ] **Replication is not ported or tested.** `replication.*` and `core.v3.replication.*` (open issues ISS-135..ISS-138).
      pgjdbc's tests are not ported yet: `LogSequenceNumberTest`, `CopyBothResponseTest`, `LogicalReplicationStatusTest`,
      `LogicalReplicationTest`, `ReplicationSlotTest`, `PhysicalReplicationTest`, `ReplicationConnectionTest`. They need a
      server with `wal_level=logical`, replication connections allowed in `pg_hba.conf`, and the `test_decoding` plugin;
      the docker test setup must provide that first.

- [ ] **`java.sql.SQLPermission` is not shimmed** (2026-11-26, ISS-293; to decide). It extends
      `java.security.BasicPermission`, and javalib has no `java.security.Permission` classes; the Security Manager that
      uses them is removed from the JDK too. Code that references the class does not link on Native. The driver keeps
      its two permissions by name (`PgConnection`, marked `// Scala Native:`).

## Found during SSL research (2026-11-18)

- [ ] **Interactive SSL key password prompt on Scala Native.** `System.console()` cannot be added to javalib's
      `java.lang.System`, so `LibPQFactory.ConsoleCallbackHandler` reports "Console is not available" on Native
      (decided 2026-11-18, `docs/SSL.md` 5.7 and 8.3); `sslpassword` and `sslpasswordcallback` work. To do: a
      `java.io.Console` shim reading `/dev/tty` with echo off (`termios`), with a `// Scala Native:` one-line
      change in `ConsoleCallbackHandler` to use it.

## Found during the SSL slice (2026-11-18)

- [ ] **`TestUtil.getURL(props)` is not a full port of pgjdbc's `TestUtil.getURL(Properties)`.** Ours takes host, port and
      database from `test.url.PGHOST/PGPORT/PGDBNAME` (enough for `SslTests`, the only caller of `setTestUrlProperty`) and
      keeps the query string of `PG_TEST_URL`. pgjdbc (`vendor/pgjdbc/testkit/.../TestUtil.java:114`) also (1) starts
      the query string with `ApplicationName=Driver Tests` and (2) appends every other `test.url.<name>` property as a
      URL-encoded `&name=value` parameter. Port both when a test needs them, or for parity (check that
      `ApplicationName` does not break tests that assert it).
