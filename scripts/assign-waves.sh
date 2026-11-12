#!/bin/bash
# Assign wave numbers to migration.tsv entries based on migration-plan.json
#
# Maps FQCNs from migration-plan.json to Java filenames in migration.tsv.
# Bridge types and cluster types each get the wave number from the plan.
# Types not in the plan get wave "unassigned".

set -uo pipefail

PROJECT_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PGJDBC_DEV="$PROJECT_ROOT/scripts/bin/pgjdbc-dev"
PLAN_JSON="$PROJECT_ROOT/migration-plan.json"
MIGRATION_TSV="$PROJECT_ROOT/scripts/data/migration.tsv"

if [ ! -f "$PLAN_JSON" ]; then
  echo "ERROR: migration-plan.json not found at $PLAN_JSON"
  exit 1
fi

# Convert FQCN to Java source path relative to org/postgresql/
# e.g. org.postgresql.core.Encoding -> core/Encoding.java
# e.g. org.postgresql.PGNotification -> PGNotification.java
fqcn_to_java_path() {
  local fqcn="$1"
  local rel="${fqcn#org.postgresql.}"
  # Replace dots with / for package path
  # e.g. core.v3.SqlSerializationContext -> core/v3/SqlSerializationContext
  echo "${rel}" | tr '.' '/' | sed 's/$/.java/'
}

# Extract all type->wave mappings from migration-plan.json
# Using basic JSON parsing with grep/sed since we can't rely on jq
assigned=0
skipped=0
not_found=0

echo "=== Assigning waves from migration-plan.json ==="

# Process each wave - extract bridge types and cluster types
# Parse JSON to get wave number and FQCNs
current_wave=""
in_bridge_types=false
in_cluster_types=false

# Use a temp file to collect type->wave mappings
TMPFILE=$(mktemp)
trap "rm -f $TMPFILE" EXIT

# Simple line-by-line JSON parsing
while IFS= read -r line; do
  # Detect wave number
  if echo "$line" | grep -q '"wave"'; then
    current_wave=$(echo "$line" | sed 's/.*"wave"[[:space:]]*:[[:space:]]*\([0-9]*\).*/\1/')
  fi

  # Detect bridge type FQCN
  if echo "$line" | grep -q '"type"[[:space:]]*:'; then
    fqcn=$(echo "$line" | sed 's/.*"type"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/')
    if [ -n "$fqcn" ] && [ -n "$current_wave" ]; then
      echo "$fqcn	$current_wave" >> "$TMPFILE"
    fi
  fi

  # Detect cluster type FQCNs (inside "types" arrays in clusters)
  # These are bare strings like "org.postgresql.core.SqlCommandType"
  if echo "$line" | grep -q '"org\.postgresql\.' && ! echo "$line" | grep -q '"type"'; then
    fqcn=$(echo "$line" | sed 's/.*"\(org\.postgresql\.[^"]*\)".*/\1/')
    if [ -n "$fqcn" ] && [ -n "$current_wave" ]; then
      # Only add if not already a bridge type entry for this FQCN
      if ! grep -q "^${fqcn}	" "$TMPFILE" 2>/dev/null; then
        echo "$fqcn	$current_wave" >> "$TMPFILE"
      fi
    fi
  fi
done < "$PLAN_JSON"

echo "  Found $(wc -l < "$TMPFILE" | tr -d ' ') type->wave mappings in migration-plan.json"
echo ""

# Now apply each mapping to migration.tsv
while IFS=$'\t' read -r fqcn wave; do
  java_path=$(fqcn_to_java_path "$fqcn")

  # Check if this entry exists in migration.tsv
  if grep -q "^${java_path}	" "$MIGRATION_TSV"; then
    "$PGJDBC_DEV" db migration set "$java_path" --wave "$wave" > /dev/null
    echo "  [wave $wave] $java_path"
    assigned=$((assigned + 1))
  else
    echo "  [not in DB] $fqcn -> $java_path"
    not_found=$((not_found + 1))
  fi
done < "$TMPFILE"

echo ""
echo "=== Results ==="
echo "  Assigned: $assigned"
echo "  Not in migration DB: $not_found"
echo ""

echo "=== Migration stats after wave assignment ==="
"$PGJDBC_DEV" db migration stats
