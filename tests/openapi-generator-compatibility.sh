#!/usr/bin/env bash
# Compile generated API/DTO types using the actual service POM in a temp project.
set -Eeuo pipefail

repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
check_directory="$(mktemp -d "${TMPDIR:-/tmp}/snapquest-codegen-check.XXXXXX")"
trap 'rm -rf "$check_directory"' EXIT

mkdir -p "$check_directory/src/main/openapi"
cp "$repository_root/contest-service/pom.xml" "$check_directory/pom.xml"
cp "$repository_root/tests/fixtures/openapi-generator-compatibility.yaml" \
    "$check_directory/src/main/openapi/contest-api.yaml"

maven_arguments=(--batch-mode --no-transfer-progress)
if [[ -n "${SNAPQUEST_MAVEN_REPO_LOCAL:-}" ]]; then
    maven_arguments+=("-Dmaven.repo.local=$SNAPQUEST_MAVEN_REPO_LOCAL")
fi

# compile includes generate-sources and uses exactly the plugin/dependency versions
# in contest-service. No Spring server or database is started by this check.
mvn -f "$check_directory/pom.xml" "${maven_arguments[@]}" compile

generated_package="$check_directory/target/generated-sources/openapi/src/main/java/ro/snapquest/contest/generated"
compiled_package="$check_directory/target/classes/ro/snapquest/contest/generated"
test -s "$generated_package/api/GeneratorCompatibilityApi.java"
test -s "$generated_package/dto/GeneratorCompatibilityPayload.java"
test -s "$compiled_package/api/GeneratorCompatibilityApi.class"
test -s "$compiled_package/dto/GeneratorCompatibilityPayload.class"
printf 'PASS generated REST interface and DTO compile with the actual Contest Service POM\n'
