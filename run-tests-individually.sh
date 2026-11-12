#!/usr/bin/env bash
# Runs each JVM test suite individually with a timeout to find which one hangs.
# Usage: ./run-tests-individually.sh [timeout_seconds]

TIMEOUT=${1:-120}  # default 2 minutes per suite

SUITES=(
  AbortTests
  BinaryStreamTests
  BlobTransactionTests
  CallableStmtTests
  CharacterStreamTests
  ClientInfoTests
  CloseOnCompletionTests
  ConcurrentStatementFetchTests
  DatabaseEncodingTests
  DatabaseMetaDataTransactionIsolationTests
  DateStyleTests
  DateTests
  DriverTests
  EncodingTests
  EnumTests
  IsValidTests
  JBuilderTests
  Jdbc3BlobTests
  Jdbc3SavepointTests
  JsonbTests
  MiscTests
  NetworkTimeoutTests
  OuterJoinSyntaxTests
  ParameterMetaDataTests
  QuotationTests
  ReplaceProcessingTests
  ResultSetRefreshTests
  ServerCursorTests
  ServerErrorTests
  ServerPreparedStmtTests
  SimpleJdbc42Tests
  SmokeTest
  StringTypeParameterTests
  TimeTests
  TypeCacheDLLStressTests
  TypesTests
  UTF8EncodingTests
)

PASSED=()
FAILED=()
HUNG=()

echo "=== Running ${#SUITES[@]} test suites individually (timeout=${TIMEOUT}s each) ==="
echo ""

for suite in "${SUITES[@]}"; do
  echo -n "tests.$suite ... "
  start=$(date +%s)
  timeout "$TIMEOUT" sbt "scala-native-jdbc-postgres-testsJVM/testOnly tests.$suite" > /tmp/test-output-$suite.log 2>&1
  exit_code=$?
  end=$(date +%s)
  elapsed=$((end - start))

  if [ $exit_code -eq 124 ]; then
    echo "HUNG (killed after ${TIMEOUT}s)"
    HUNG+=("$suite")
  elif [ $exit_code -eq 0 ]; then
    echo "PASSED (${elapsed}s)"
    PASSED+=("$suite")
  else
    echo "FAILED (${elapsed}s, exit=$exit_code)"
    FAILED+=("$suite")
  fi
done

echo ""
echo "=== Summary ==="
echo "Passed: ${#PASSED[@]}"
echo "Failed: ${#FAILED[@]}"
for s in "${FAILED[@]}"; do echo "  - $s (log: /tmp/test-output-$s.log)"; done
echo "Hung:   ${#HUNG[@]}"
for s in "${HUNG[@]}"; do echo "  - $s (log: /tmp/test-output-$s.log)"; done
