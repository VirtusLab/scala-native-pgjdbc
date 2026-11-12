#!/bin/bash
# Detect already-ported files and update migration.tsv statuses.
#
# For main source files:
#   Matches Scala files in scala-native-jdbc-postgres/src/main/scala/org/postgresql/
#   back to their Java originals in the migration database and marks them as "done".
#
# For test files:
#   Tests are ported to scala-native-jdbc-postgres-tests/src/test/scala/tests/
#   with extension .scala (enabled) or .ignored (ported but disabled).
#   Since migration.tsv only tracks main source files, test status is printed as a summary.

set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PGJDBC_DEV="$PROJECT_ROOT/scripts/bin/pgjdbc-dev"
MIGRATION_TSV="$PROJECT_ROOT/scripts/data/migration.tsv"
IMPL_DIR="$PROJECT_ROOT/scala-native-jdbc-postgres/src/main/scala/org/postgresql"
VENDOR_DIR="$PROJECT_ROOT/vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql"
TEST_DIR="$PROJECT_ROOT/scala-native-jdbc-postgres-tests/src/test/scala/tests"

echo "=== Detecting ported source files ==="

# Build a map of Scala filename (without .scala) -> relative path from impl dir
matched=0
unmatched=0

for scala_file in $(find "$IMPL_DIR" -name '*.scala' -type f); do
  # Get relative path from impl dir: e.g. core/Encoding.scala
  rel_path="${scala_file#$IMPL_DIR/}"
  # Derive the Java filename: core/Encoding.scala -> core/Encoding.java
  java_rel="${rel_path%.scala}.java"

  # Check if this Java file exists in vendor source
  if [ -f "$VENDOR_DIR/$java_rel" ]; then
    # Check if it's in the migration DB and not already done
    if grep -q "^${java_rel}	" "$MIGRATION_TSV"; then
      # Update status to done, set scala_path
      scala_rel="org/postgresql/$rel_path"
      "$PGJDBC_DEV" db migration set "$java_rel" --status done --notes "auto-detected by detect-ported.sh" > /dev/null 2>&1
      echo "  [done] $java_rel -> $scala_rel"
      matched=$((matched + 1))
    fi
  else
    echo "  [no-match] $rel_path (no Java original found)"
    unmatched=$((unmatched + 1))
  fi
done

echo ""
echo "Source files: $matched marked as done, $unmatched without Java original"

echo ""
echo "=== Test file status ==="

enabled=$(find "$TEST_DIR" -name '*.scala' -type f | wc -l | tr -d ' ')
disabled=$(find "$TEST_DIR" -name '*.ignored' -type f | wc -l | tr -d ' ')
total=$((enabled + disabled))

echo "  Total ported:  $total"
echo "  Enabled (.scala):   $enabled"
echo "  Disabled (.ignored): $disabled"

echo ""
echo "=== Migration stats after update ==="
"$PGJDBC_DEV" db migration stats
