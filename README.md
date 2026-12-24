# scala-native-pgjdbc

A Scala Native port of [pgjdbc](https://github.com/pgjdbc/pgjdbc), the PostgreSQL JDBC driver: a drop-in
replacement with the same `org.postgresql.*` packages, public API and behaviour, including pgjdbc's own
implementation of the PostgreSQL wire protocol (no libpq). It is ported from pgjdbc 42.7.10, and pgjdbc's test
suites are ported with it and run on Scala Native.

## Status

The first release will be 0.1.0. Until then, every commit to `main` is published as `0.1.0-SNAPSHOT`.

- Scala 3.3 (LTS) or newer, Scala Native 0.5.14 or newer.
- Tested on macOS (arm64) and Linux (x86_64, aarch64) against PostgreSQL 16. Windows is not tested.
- Performance is not tuned yet: the driver is about 1.5× slower than pgjdbc on the JVM overall, with round trips,
  writes and concurrency close to the JVM. Faster encoding and decoding is planned before 1.0.0.

## Installation

sbt:

```scala
resolvers += Resolver.sonatypeCentralSnapshots // only for -SNAPSHOT versions
libraryDependencies += "org.virtuslab" %%% "scala-native-pgjdbc" % "0.1.0-SNAPSHOT"
```

scala-cli:

```scala
//> using platform scala-native
//> using repository https://central.sonatype.com/repository/maven-snapshots
//> using dep org.virtuslab::scala-native-pgjdbc::0.1.0-SNAPSHOT
```

The driver also brings `scala-native-jdbc` (the `java.sql` and `javax.sql` API for Scala Native) and
[scala-java-time](https://github.com/cquiroz/scala-java-time) with its time-zone database.
The driver defines no JDK class that Scala Native's javalib, scala-java-time or scala-java-locales also define, so the
order of your dependencies doesn't matter.

## Native libraries

The driver links OpenSSL (`libssl`, `libcrypto`; 3.x or 4.x) for TLS, SCRAM authentication and the other
cryptography the JDK provides on the JVM. Scala Native's own `java.util.zip` links zlib.

- **Debian, Ubuntu:** `apt install libssl-dev zlib1g-dev`
- **Fedora, RHEL:** `dnf install openssl-devel zlib-devel`
- **Arch:** `pacman -S openssl zlib`
- **macOS:** `brew install openssl@3` (zlib comes with macOS).

On macOS, Scala Native searches `/opt/homebrew/lib` (and `/usr/local/lib`) by default. Homebrew's `openssl@3`
is keg-only, so its libraries are only there if some OpenSSL formula is linked. If linking fails with
`library 'ssl' not found` (or `'crypto'`), point the linker at the keg in one of these ways:

```scala
// sbt
nativeConfig ~= { c =>
  c.withLinkingOptions(c.linkingOptions :+ "-L/opt/homebrew/opt/openssl@3/lib")
}
```

```scala
// scala-cli
//> using nativeLinking -L/opt/homebrew/opt/openssl@3/lib
```

```sh
# or, without changing the build (Scala Native then searches only these directories)
export SCALANATIVE_LIB_DIRS="$(brew --prefix openssl@3)/lib"
```

The same options select a specific OpenSSL when several are installed.

## Usage

Connect as with pgjdbc. One difference: Scala Native loads `META-INF/services` providers only when the build
lists them, so `DriverManager` finds the driver only if it is registered. In sbt, list it:

```scala
nativeConfig ~= (_.withServiceProviders(Map("java.sql.Driver" -> Seq("org.postgresql.Driver"))))
```

Or initialize the driver before the first `DriverManager` call, as JDBC code did before service loading (this
also works in scala-cli, which cannot list service providers):

```scala
org.postgresql.Driver.isRegistered() // initializing the driver registers it with DriverManager
```

A `DataSource` (`org.postgresql.ds.PGSimpleDataSource`, `PGConnectionPoolDataSource`, `PGXADataSource`) needs no
registration.

```scala
import java.sql.DriverManager

@main def run(): Unit =
  org.postgresql.Driver.isRegistered()
  val conn = DriverManager.getConnection("jdbc:postgresql://localhost:5432/mydb?sslmode=require", "user", "secret")
  try
    val ps = conn.prepareStatement("select ?::int + 1")
    ps.setInt(1, 41)
    val rs = ps.executeQuery()
    rs.next()
    println(rs.getInt(1)) // 42
  finally conn.close()
```

## Differences from pgjdbc on the JVM

- **OSGi:** `org.postgresql.osgi` is not ported.
- **XML:** `SQLXML` works with strings, binary and character streams, `StreamSource` and `StreamResult`. The DOM, SAX
  and StAX sources and results (also `getSource(null)` and `setResult(null)`, which mean DOM) throw
  `SQLFeatureNotSupportedException`: Scala Native has no XML parser. `xmlFactoryFactory` has no effect.
- **Authentication:** GSSAPI/Kerberos and SSPI are not supported. Password, MD5, SCRAM-SHA-256 (with channel
  binding) and TLS client certificates are.
- **Error messages** are in English only; pgjdbc's translations are not included.
- **TLS:**
  - Key and trust stores must be PKCS#12; there is no JKS support.
  - Without `javax.net.ssl.trustStore`, the default trust store is OpenSSL's (the system CA bundle, or
    `SSL_CERT_FILE` / `SSL_CERT_DIR`).
  - The full list is in [docs/SSL.md](docs/SSL.md), section 5.9.
- **Default time zone:** the driver uses `TimeZone.getDefault()` like pgjdbc, and on Scala Native that is
  scala-java-time's, which is `UTC` until the application sets it (scala-java-time 2.7.0, the last release for
  Scala 3.3; `ZoneId.systemDefault()` is `UTC` too). Timestamps without a time zone are read and written in that
  zone, and it is sent to the server as the session's `TimeZone`. To use another zone, set it at startup:
  ```scala
  java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Warsaw"))
  ```
  Zones keep their daylight saving time in the driver, although scala-java-time's `TimeZone` keeps only a fixed
  offset: the driver looks the zone's rules up by its ID.
- **`java.sql.SQLPermission`** is not available; Scala Native has no `java.security.BasicPermission`, its superclass.
- **Classes named in connection properties** (`socketFactory`, `sslfactory`, `sslhostnameverifier`,
  `sslpasswordcallback`): Scala Native can instantiate a class by name only if it is annotated. Without the annotation
  the connection fails with a `ClassNotFoundException` as the cause:
  ```scala
  import scala.scalanative.reflect.annotation.EnableReflectiveInstantiation

  @EnableReflectiveInstantiation
  class MySocketFactory(arg: String) extends javax.net.SocketFactory { /* ... */ }
  ```
  Subclasses of the driver's own types do not need it: `org.postgresql.plugin.AuthenticationPlugin`,
  `org.postgresql.ssl.WrappedFactory` and `org.postgresql.util.PGobject`.
- **Java arrays as parameters:** Scala Native arrays of objects do not know their element type, so the driver infers it
  from the elements. An empty or all-null `String[]` is sent without a type, and the server decides it from the
  context; where it cannot, add a cast (`?::text[]`) or use `Connection.createArrayOf`. Arrays of primitives are not
  affected. See [docs/ARRAYS.md](docs/ARRAYS.md).
- **Java object serialization** is not available on Scala Native, so data sources and `PGobject`s cannot be serialized.
- **Linux:** `Socket.getReceiveBufferSize`/`getSendBufferSize` return twice the size that was set
  ([scala-native#5826](https://github.com/scala-native/scala-native/issues/5826)), so a buffer size copied from
  one connection's socket to another doubles. This affects buffer sizes only, not results.

## Building and testing

The build uses sbt and JDK 21. The tests need a PostgreSQL server configured like pgjdbc's test server: TLS,
`hstore`, prepared transactions, logical replication and two hot standbys. `docker-compose.yml` starts one (the TLS certificates come
from the `vendor/pgjdbc` submodule):

```sh
git submodule update --init vendor/pgjdbc
docker compose up -d
sbt -J-Xmx6G -J-Xss4M scala-native-jdbc-postgres/test scala-native-jdbc-postgres-testsNative/test
```

Linking the test binary needs a 6 GB heap. Set `PG_TEST_URL`, `PG_TEST_USER` and `PG_TEST_PASSWORD` to use
another server.

The tests link JDK-accurate `java.util.TimeZone` and `java.text.SimpleDateFormat` classes from
`scala-native-jdbc-test-shims`, which is never published; applications get scala-java-time's and
scala-java-locales'. `downstream-check/` builds a small application that way against locally published jars and
runs it against the same server (instructions in `downstream-check/project.scala`).

## License

Apache-2.0 (`LICENSE`). The driver is ported from pgjdbc (BSD-2-Clause, `LICENSE-pgjdbc`) and includes code from
OnGres (BSD-2-Clause, `LICENSE-ongres`), from [scala-native-jdbc](https://github.com/lolgab/scala-native-jdbc)
by Lorenzo Gabriele (Apache-2.0) and the bundled [utf8proc](https://github.com/JuliaStrings/utf8proc) (MIT); see
`NOTICE`.

## Trademarks

Java and JDBC are trademarks or registered trademarks of Oracle and/or its affiliates. This project is not
affiliated with or endorsed by Oracle.
