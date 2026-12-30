# OnGres SCRAM sources (reference only, not compiled)

pgjdbc 42.7.10 shades `com.ongres.scram:scram-client:3.2` for SCRAM-SHA-256 authentication. These are the
official `-sources.jar` contents from Maven Central, unpacked as the reference for the 1:1 Scala port in
`scala-native-jdbc-postgres/src/main/scala/com/ongres/` (PLAN.md §2.3, Slice 1).

| Directory | Artifact |
|---|---|
| `scram-client-3.2/` | `com.ongres.scram:scram-client:3.2` |
| `scram-common-3.2/` | `com.ongres.scram:scram-common:3.2` |
| `saslprep-2.2/` | `com.ongres.stringprep:saslprep:2.2` |
| `stringprep-2.2/` | `com.ongres.stringprep:stringprep:2.2` |

License: BSD-2-Clause, Copyright (c) OnGres, Inc. (the sources jars do not include the license file;
see https://github.com/ongres/scram).

Refresh with `cs fetch --sources --intransitive <artifact>` and unzip the `-sources.jar` here.
