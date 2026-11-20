# TODO

Open follow-ups that are not tracked as re-scale issues. Remove an entry when it is done.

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

## Found during the XA slice (2026-11-20)

- [ ] **The core `java.sql` / `javax.sql` shims in `scala-native-jdbc/` are not JDK-complete** (ISS-291, ISS-293).
      `java.sql.Connection` extends only `AutoCloseable` (the JDK's extends `Wrapper` too) and declares 13 of the JDK's
      abstract members; no JDBC 4.3 builders exist (`XADataSource.createXAConnectionBuilder`,
      `DataSource.createConnectionBuilder`, `ConnectionBuilder`, `XAConnectionBuilder`, `ShardingKeyBuilder`, ...).
      Drivers compile against the JDK's interfaces, so calls work, but on Native a connection is not a `java.sql.Wrapper`
      (type tests / pattern matches on the JDK supertype fail) and a JDK default method missing from the shim does not
      exist at all. Fix: make every `java.sql`/`javax.sql` shim match the JDK member-for-member (same parents, abstract
      members, default bodies, `final val` constants); this module is shared with the SQLite and DuckDB drivers, so
      rebuild and test those too.
