#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

required_files=(
  "README.md"
  "compose.yaml"
  "docs/architecture/design-alignment.md"
  "docs/openapi/openapi.yaml"
  "frontend/package.json"
  "backend/pom.xml"
)

required_modules=(
  "account"
  "task"
  "space"
  "ai"
  "governance"
  "notification"
  "audit"
  "shared"
)

for file in "${required_files[@]}"; do
  test -f "${repo_root}/${file}" || { echo "missing ${file}" >&2; exit 1; }
done

for module in "${required_modules[@]}"; do
  test -f "${repo_root}/backend/src/main/java/com/aicm/${module}/package-info.java" || {
    echo "missing backend module ${module}" >&2
    exit 1
  }
done

echo "AICM structure verification passed."

