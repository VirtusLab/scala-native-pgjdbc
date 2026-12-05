# scala-native-pgjdbc

A Scala Native port of [pgjdbc](https://github.com/pgjdbc/pgjdbc), the PostgreSQL JDBC driver: a drop-in
replacement with the same `org.postgresql.*` packages, public API and behaviour, including pgjdbc's own
implementation of the PostgreSQL wire protocol (no libpq).

## Usage

Not released yet. The driver will be published as:

```scala
"org.virtuslab" %%% "scala-native-pgjdbc" % "<version>"
```

It links OpenSSL 3 (`libcrypto`, `libssl`) for TLS, SCRAM and the other cryptography the JDK provides on the JVM.

## License

Apache-2.0 (`LICENSE`). The driver is ported from pgjdbc (BSD-2-Clause, `LICENSE-pgjdbc`) and includes code from
OnGres (BSD-2-Clause, `LICENSE-ongres`) and from [scala-native-jdbc](https://github.com/lolgab/scala-native-jdbc)
by Lorenzo Gabriele (Apache-2.0); see `NOTICE`.

## Trademarks

Java and JDBC are trademarks or registered trademarks of Oracle and/or its affiliates. This project is not
affiliated with or endorsed by Oracle.
