# utf8proc 2.9.0 (bundled)

Unicode normalization backend for the `java.text.Normalizer` shim in
`scala-native-jdbc-postgres/src/main/scala/java/text/Normalizer.scala`, which SCRAM's SASLprep
(`com.ongres.stringprep.Stringprep`) needs for NFKC.

Source: the utf8proc v2.9.0 release tarball (sha256
`18c1626e9fc5a2e192311e36b3010bfc698078f692888940f1fa150547abb0c1`). License: MIT, see `LICENSE.md`.

It is bundled rather than linked as a system library so that the binary needs no extra system dependency.
Scala Native compiles every `.c` file under `resources/scala-native`.

The only modification: `utf8proc_data.c` was renamed to `utf8proc_data.inc`, and the `#include` in
`utf8proc.c` was changed to match. The data file is `#include`d by `utf8proc.c` and cannot compile on its
own.
