#!/usr/bin/env bash
# Reproducer for: @EnableReflectiveInstantiation registration lost on incremental compile.
# Scala 3.10.1, Scala Native 0.5.14, sbt 1.13.2. Two sub-projects:
#   plain  - annotated root example.Base (name not in the JDK), subclass example.Sub
#   shadow - annotated root is our own javax.net.SocketFactory (also a JDK class name), subclass example.Sub
# Steps: clean build + run (expect Sub registered), edit only Sub.scala, incremental build + run.
set -u
cd "$(dirname "$0")"
SUBS="plain/src/main/scala/Sub.scala shadow/src/main/scala/Sub.scala"
nir() { for p in plain shadow; do echo "  $p Sub.nir registerInstantiatableClass refs: $(strings $p/target/scala-3.10.1/classes/example/Sub.nir | grep -c registerInstantiatableClass)"; done; }
echo "== clean build + run =="
clean_out=$(sbtn "clean; plain/run; shadow/run" 2>&1); echo "$clean_out" | grep -E 'compiling|OK:|BUG:|\[error\]'
nir
sed -i '' 's/Sub v1/Sub v2/' $SUBS
echo "== edited only Sub.scala (v1 -> v2); incremental build + run =="
inc_out=$(sbtn "plain/run; shadow/run" 2>&1); echo "$inc_out" | grep -E 'compiling|OK:|BUG:|\[error\]'
nir
sed -i '' 's/Sub v2/Sub v1/' $SUBS
sbtn shutdown >/dev/null 2>&1
for p in plain shadow; do
  line=$(echo "$inc_out" | grep -E 'OK:|BUG:' | { [ $p = plain ] && sed -n 1p || sed -n 2p; })
  case "$line" in BUG:*) echo "variant $p: lost registration after incremental compile";; OK:*) echo "variant $p: registration kept";; esac
done
# Only the shadow variant is expected to fail: in an incremental run scalac resolves javax.net.SocketFactory
# from the JDK (which has no @EnableReflectiveInstantiation), not from the project's own class.
if [ "$(echo "$clean_out" | grep -c 'OK:')" -ne 2 ]; then echo "RESULT: INCONCLUSIVE (clean build did not register both)"
elif echo "$inc_out" | grep -q 'BUG:'; then echo "RESULT: REPRODUCED"
elif [ "$(echo "$inc_out" | grep -c 'OK: .*v2')" -eq 2 ]; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (unexpected output)"; fi
