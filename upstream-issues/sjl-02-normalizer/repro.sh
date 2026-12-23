#!/usr/bin/env bash
# 1. JVM reference output.
# 2. Scala Native link without a system libutf8proc (shows the @link("utf8proc") requirement).
# 3. Scala Native run against libutf8proc.a built here from Debian's utf8proc 2.12.0 source tarball
#    (deb.debian.org, sha256 checked) into target/utf8proc. A system libutf8proc (pkg-config) is used instead
#    when present.
set -u
cd "$(dirname "$0")"
UV=2.12.0
SHA=f564011d38b2888d583d510b08e69ffa15aa117155db1b9b49ef1dfe1fa25111

echo "== JVM"
scala-cli run repro.scala --platform jvm -q 2>&1 | grep -v '^\['

linkreq=0
if pkg-config --exists libutf8proc 2>/dev/null || pkg-config --exists utf8proc 2>/dev/null; then
  echo "== system libutf8proc found via pkg-config: skipping the missing-library link check"
  LIBDIR=$(pkg-config --variable=libdir libutf8proc 2>/dev/null || pkg-config --variable=libdir utf8proc)
else
  echo "== Scala Native, no libutf8proc installed (pkg-config: none)"
  out=$(scala-cli run repro.scala 2>&1)
  echo "$out" | grep -E "Linking with|library 'utf8proc' not found|cannot find -lutf8proc"
  echo "$out" | grep -qE "library 'utf8proc' not found|cannot find -lutf8proc" && { echo "BUG: linking needs a system libutf8proc"; linkreq=1; }

  D=target/utf8proc
  if [ ! -f "$D/libutf8proc.a" ]; then
    mkdir -p "$D"
    ( cd "$D" &&
      curl -fsSLO "https://deb.debian.org/debian/pool/main/u/utf8proc/utf8proc_${UV}.orig.tar.gz" &&
      echo "$SHA  utf8proc_${UV}.orig.tar.gz" | shasum -a 256 -c - >/dev/null &&
      tar xzf "utf8proc_${UV}.orig.tar.gz" &&
      cc -O2 -c "utf8proc-${UV}/utf8proc.c" -o utf8proc.o &&
      ar rcs libutf8proc.a utf8proc.o ) || { echo "RESULT: INCONCLUSIVE (could not build utf8proc ${UV})"; exit 0; }
  fi
  LIBDIR=$PWD/$D
fi

echo "== Scala Native, linked with -L$LIBDIR"
nat=$(scala-cli run repro.scala --native-linking "-L$LIBDIR" 2>&1 | grep -v '^\[')
echo "$nat"

if echo "$nat" | grep -q '^BUG' || [ $linkreq = 1 ]; then echo "RESULT: REPRODUCED"
elif echo "$nat" | grep -q '^OK'; then echo "RESULT: NOT REPRODUCED"
else echo "RESULT: INCONCLUSIVE (Native run produced no result)"; fi
